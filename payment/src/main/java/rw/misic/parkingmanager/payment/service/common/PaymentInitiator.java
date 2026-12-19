package rw.misic.parkingmanager.payment.service.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.identity_util.IdentityUtil;
import rw.misic.parkingmanager.identity_util.SessionLite;
import rw.misic.parkingmanager.integration_util.IntegrationCallResult;
import rw.misic.parkingmanager.integration_util.IntegrationUtil;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.payment.config.PaymentProperties;
import rw.misic.parkingmanager.payment.models.common.BalanceCheckResponse;
import rw.misic.parkingmanager.payment.models.common.BalanceCheckType;
import rw.misic.parkingmanager.payment.models.common.InitiatePaymentRequest;
import rw.misic.parkingmanager.payment.models.common.PaymentStatus;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentMethod;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PendingTransactionRecon;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PaymentMethodReadRepository;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PaymentTransactionReadRepository;
import rw.misic.parkingmanager.payment.repository.write.parking_manager.PaymentTransactionWriteRepository;
import rw.misic.parkingmanager.payment.repository.write.parking_manager.PendingTransactionReconWriteRepository;
import rw.misic.parkingmanager.payment.service.resolver.ContextResolver;
import rw.misic.parkingmanager.payment.service.resolver.FormConfigValidator;
import rw.misic.parkingmanager.utilities.UtilIdGenerator;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.Date;
import java.util.Map;

/**
 * Orchestrates: validate form → resolve context → create PENDING transaction → delegate to
 * integrations module (async or sync). The async path produces a {@code DomainEvent<IntegrationCallResult>}
 * that {@link rw.misic.parkingmanager.payment.service.event.PaymentResultListener} consumes to
 * flip the transaction. The sync path updates the transaction inline and returns the final state.
 */
@Service
public class PaymentInitiator {

    private static final Logger log = LoggerFactory.getLogger(PaymentInitiator.class);

    /**
     * MoMo REQUESTSTATUS codes that mean "accepted, outcome still pending" — we park the
     * transaction in PENDING_UPSTREAM and let the status-check scheduler poll until a
     * terminal code lands. Kept here rather than in the integration template because the
     * template's success/error mappings are by-value; this is the middle category.
     *
     * <p>Only 301 (PIN prompt pushed). 307 was previously here but the upstream team clarified
     * it's a terminal failure (handled via {@code momoErrorMapping}), not a pending state.
     */
    private static final java.util.Set<String> PENDING_STATUS_HINTS = java.util.Set.of("301");

    private final PaymentMethodReadRepository methodRepo;
    private final PaymentTransactionReadRepository txnReadRepo;
    private final PaymentTransactionWriteRepository txnRepo;
    private final PendingTransactionReconWriteRepository reconRepo;
    private final FormConfigValidator validator;
    private final ContextResolver resolver;
    private final IdentityUtil identity;
    private final IntegrationUtil integration;
    private final ParkingLogReadRepository parkingLogRepo;
    private final BalanceCheckService balanceCheckService;
    private final PaymentProperties props;

    public PaymentInitiator(PaymentMethodReadRepository methodRepo,
                            PaymentTransactionReadRepository txnReadRepo,
                            PaymentTransactionWriteRepository txnRepo,
                            PendingTransactionReconWriteRepository reconRepo,
                            FormConfigValidator validator,
                            ContextResolver resolver,
                            IdentityUtil identity,
                            IntegrationUtil integration,
                            ParkingLogReadRepository parkingLogRepo,
                            BalanceCheckService balanceCheckService,
                            PaymentProperties props) {
        this.methodRepo = methodRepo;
        this.txnReadRepo = txnReadRepo;
        this.txnRepo = txnRepo;
        this.reconRepo = reconRepo;
        this.validator = validator;
        this.resolver = resolver;
        this.identity = identity;
        this.integration = integration;
        this.parkingLogRepo = parkingLogRepo;
        this.balanceCheckService = balanceCheckService;
        this.props = props;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public PaymentTransaction initiate(InitiatePaymentRequest request, String callerSessionId) {
        PaymentMethod method = methodRepo.findByName(request.methodName())
                .orElseThrow(() -> ApplicationException.badRequest("PAYMENT_METHOD_UNKNOWN",
                        "no payment method named " + request.methodName()));
        if (!method.isEnabled()) {
            throw ApplicationException.badRequest("PAYMENT_METHOD_DISABLED",
                    "payment method " + request.methodName() + " is disabled");
        }

        // A valid session is required — TOKEN-sourced form fields (userId, phoneNumber, …) must come
        // from the server-side session, never from the request body. No session = no payment.
        if (callerSessionId == null || callerSessionId.isBlank()) {
            throw ApplicationException.unauthorized("PAYMENT_SESSION_REQUIRED",
                    "payment requires an authenticated session");
        }
        SessionLite session = identity.findSession(callerSessionId)
                .orElseThrow(() -> ApplicationException.unauthorized("PAYMENT_SESSION_INVALID",
                        "session " + callerSessionId + " not found or no longer active"));
        if (!session.active()) {
            throw ApplicationException.unauthorized("PAYMENT_SESSION_INACTIVE",
                    "session " + callerSessionId + " is inactive");
        }

        // Dedup guard — reject any second attempt for the same (userId, methodName,
        // clientReference) tuple. Blocks double-taps + silent mobile retries before we do
        // any expensive work (form validation, context resolution, upstream call).
        String clientReference = request.clientReference() == null ? null : request.clientReference().trim();
        if (clientReference == null || clientReference.isBlank()) {
            throw ApplicationException.badRequest("PAYMENT_CLIENT_REFERENCE_REQUIRED",
                    "clientReference is required — generate a UUID per intent and reuse on retry");
        }
        txnReadRepo.findFirstByUserIdAndMethodNameAndClientReference(
                session.userId(), method.getName(), clientReference)
                .ifPresent(prior -> {
                    throw new ApplicationException(409, "PAYMENT_DUPLICATE_REQUEST",
                            "payment " + prior.getId() + " already exists for this clientReference; " +
                                    "re-fetch it with GET /payment/transaction/" + prior.getId());
                });

        validator.validate(method.getFormConfig(), request.form());

        // Pre-generate the transaction id so the resolver can surface it as TXN_ID / FORM_OR_AUTO
        // fallback in the same call that sends to upstream. The row saved below pins this id.
        String txnId = UtilIdGenerator.generateUUID();
        Map<String, Object> context = resolver.resolve(method.getFormConfig(), request.form(), session, txnId);

        BigDecimal amount = getAmount(context);
        String destinationRef = pickDestination(context);

        // Payment-total validation — only kicks in when prepayment is disallowed. Two shapes:
        //  - parking-log flow (form.parkingLogId present) — compare amount to the log's payableAmount
        //  - casual flow (no parkingLogId) — fetch upstream dues and apply sign rules
        enforcePaymentCap(context, amount, destinationRef);

        PaymentTransaction txn = new PaymentTransaction();
        txn.setId(txnId);
        txn.setClientReference(clientReference);
        txn.setMethodName(method.getName());
        txn.setKind(method.getKind());
        txn.setAmount(amount);
        txn.setCurrency(stringOrNull(context.get("currency")));
        txn.setDestinationRef(destinationRef);
        txn.setUserId(session.userId());
        // The audit column `created_by` is what the recon matcher joins on (see
        // PendingTransactionRecon flow), so keep it in lock-step with user_id instead of
        // relying on a JPA auditor that may not be wired for this write path.
        txn.setCreatedBy(session.userId());
        txn.setStatus(PaymentStatus.PENDING);
        txn.setRequestedAt(new Date());
        txn.setRequestContext(UtilSerializer.toJsonNode(context));
        PaymentTransaction saved = txnRepo.save(txn);

        // Bulk-recon enrolment — fire-and-forget hint to the recon scheduler. Only MoMo
        // (MTN/Airtel) today; CASH/CARD/BANK don't go through the upstream recon feed. The row
        // persists independently of whether the async dispatch below succeeds, so a crashed
        // upstream call still leaves us a reconciliation trail.
        if (props.getRecon().isEnabled() && method.getKind() == rw.misic.parkingmanager.payment.models.common.PaymentKind.MOMO) {
            PendingTransactionRecon recon = new PendingTransactionRecon();
            recon.setUserId(session.userId());
            recon.setReconCreatedAt(saved.getCreatedDate() != null ? saved.getCreatedDate() : new Date());
            recon.setNextRecon(new Date(System.currentTimeMillis() + props.getRecon().getInitialReconDelayMs()));
            recon.setCreatedBy(session.userId());
            reconRepo.save(recon);
        }

        // CASH (and any internal-only methods) have no integration template — mark done + bail.
        if (method.getIntegrationTemplate() == null || method.getIntegrationTemplate().isBlank()) {
            saved.setStatus(PaymentStatus.SUCCESS);
            saved.setRespondedAt(new Date());
            return txnRepo.save(saved);
        }

        // Dispatch mode is derived from the method's kind — clients don't choose:
        //  • CASH → SYNC, so the field worker sees the terminal state on the response.
        //  • MOMO (MTN/Airtel) → ASYNC, so the PIN-prompt latency doesn't hold the HTTP connection;
        //    the row flips later via webhook callback or check-status.
        boolean sync = method.getKind() == rw.misic.parkingmanager.payment.models.common.PaymentKind.CASH;
        if (sync) {
            IntegrationCallResult result = integration.invokeSync(method.getIntegrationTemplate(), context, saved.getId());
            return applyResult(saved, result, method);
        }
        integration.invokeAsync(method.getIntegrationTemplate(), context, saved.getId());
        log.info("payment {} dispatched to {} (async, correlationId={})",
                saved.getId(), method.getIntegrationTemplate(), saved.getId());
        return saved;
    }

    /**
     * Called by the sync path, by the result listener, and by the check-status scheduler.
     * Idempotent on repeated terminal results.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public PaymentTransaction applyResult(PaymentTransaction txn, IntegrationCallResult result, PaymentMethod method) {
        if (txn.getStatus() == PaymentStatus.SUCCESS || txn.getStatus() == PaymentStatus.FAILED) {
            return txn;
        }
        if (result == null) {
            txn.setStatus(PaymentStatus.PENDING_UPSTREAM);
            return txnRepo.save(txn);
        }
        txn.setRespondedAt(new Date());
        if (result.requestBody() != null) txn.setRawRequest(result.requestBody());
        if (result.responseBody() != null) txn.setRawResponse(result.responseBody());
        if (result.mappedResponse() != null && !result.mappedResponse().isEmpty()) {
            txn.setMappedResponse(UtilSerializer.toJsonNode(result.mappedResponse()));
            Object ref = result.mappedResponse().get("upstreamRef");
            if (ref != null) txn.setUpstreamRef(String.valueOf(ref));
            // MoMo signals "accepted, still in flight" with either 301 (PIN prompt pushed) or
            // 307 (unknown/new SP request). Both mean: the gateway took the request but the
            // subscriber hasn't confirmed yet, so we park in PENDING_UPSTREAM and let the
            // check-status scheduler poll until a terminal code lands.
            Object statusHint = result.mappedResponse().get("statusHint");
            if (statusHint != null && PENDING_STATUS_HINTS.contains(String.valueOf(statusHint))) {
                moveToPendingUpstream(txn, method);
                return txnRepo.save(txn);
            }
        }
        if (result.success()) {
            txn.setStatus(PaymentStatus.SUCCESS);
            txn.setNextCheckStatusAt(null);
        } else {
            txn.setStatus(PaymentStatus.FAILED);
            txn.setErrorCode(result.errorCode());
            txn.setErrorMessage(result.errorMessage());
            txn.setNextCheckStatusAt(null);
        }
        return txnRepo.save(txn);
    }

    /** Overload for callers that already have the transaction but not the method. Looks it up. */
    public PaymentTransaction applyResult(PaymentTransaction txn, IntegrationCallResult result) {
        PaymentMethod m = methodRepo.findByName(txn.getMethodName()).orElse(null);
        return applyResult(txn, result, m);
    }

    /** Flip to PENDING_UPSTREAM and schedule the first status check (if the method supports it). */
    private static void moveToPendingUpstream(PaymentTransaction txn, PaymentMethod method) {
        txn.setStatus(PaymentStatus.PENDING_UPSTREAM);
        if (method != null && method.getCheckStatusTemplate() != null
                && !method.getCheckStatusTemplate().isBlank()) {
            long initialWait = readLong(method.getCheckStatusConfig(), "initialWaitMs", 30_000L);
            txn.setNextCheckStatusAt(new Date(System.currentTimeMillis() + initialWait));
        } else {
            txn.setNextCheckStatusAt(null);
        }
    }

    private static long readLong(JsonNode node, String key, long fallback) {
        if (node == null || !node.has(key) || node.get(key).isNull()) return fallback;
        return node.get(key).isIntegralNumber() ? node.get(key).asLong() : fallback;
    }

    private static BigDecimal getAmount(Map<String, Object> ctx) {
        Object a = ctx.get("amount");
        if (a == null) return null;
        try { return new BigDecimal(String.valueOf(a)); }
        catch (NumberFormatException ex) { return null; }
    }

    private static String pickDestination(Map<String, Object> ctx) {
        for (String key : new String[]{"destAccountId", "dest_plate_num", "destChargeId", "numberPlate", "plate"}) {
            Object v = ctx.get(key);
            if (v != null) return String.valueOf(v);
        }
        return null;
    }

    private static String stringOrNull(Object o) { return o == null ? null : String.valueOf(o); }

    /* -------------------- payment-cap validation -------------------- */

    /**
     * Guard against over-payment when the ops config disallows prepayment. Two code paths:
     *
     * <ol>
     *   <li><b>Parking-log driven</b> — the form carries a {@code parkingLogId}. We fetch the
     *     row, use its {@code payableAmount} (computed from {@code parkingCharges} and
     *     {@code existingBalance}) and reject amounts over that.</li>
     *   <li><b>Casual / ad-hoc</b> — no parking log in play. We ask upstream for the vehicle's
     *     current dues (signed):
     *     <ul>
     *       <li>negative → vehicle owes {@code |dues|}; accept {@code amount ≤ |dues|}</li>
     *       <li>positive or zero → vehicle has credit or clean account → refuse any payment</li>
     *     </ul>
     *   </li>
     * </ol>
     *
     * Flipping {@code payment.prepayment-enabled = true} skips the whole method.
     */
    private void enforcePaymentCap(Map<String, Object> context, BigDecimal amount, String destinationRef) {
        // Basic sanity always applies — zero / negative amounts are never valid regardless of
        // the prepayment flag. Only the cap check (payable / dues) is config-gated.
        if (amount == null || amount.signum() <= 0) {
            throw ApplicationException.badRequest("PAYMENT_AMOUNT_INVALID",
                    "payment amount must be a positive number");
        }
        if (props.isPrepaymentEnabled()) return;

        Object parkingLogIdRaw = context.get("parkingLogId");
        String parkingLogId = parkingLogIdRaw == null ? null : String.valueOf(parkingLogIdRaw).trim();
        if (parkingLogId != null && !parkingLogId.isBlank()) {
            enforceAgainstParkingLog(parkingLogId, amount);
        } else {
            enforceAgainstUpstreamDues(destinationRef, amount);
        }
    }

    private void enforceAgainstParkingLog(String parkingLogId, BigDecimal amount) {
        ParkingLog pl = parkingLogRepo.findById(parkingLogId).orElseThrow(() ->
                ApplicationException.badRequest("PAYMENT_PARKING_LOG_UNKNOWN",
                        "parking log " + parkingLogId + " not found"));

        // Active subscription on the vehicle short-circuits — nothing is payable against this
        // log regardless of charges or legacy balance. Any attempt is a "no payment required"
        // refusal rather than a cap error so the mobile UX reads correctly.
        if (pl.hasActiveSubscription()) {
            throw ApplicationException.badRequest("PAYMENT_SUBSCRIPTION_ACTIVE",
                    "vehicle has an active subscription; no payment required on log " + parkingLogId);
        }

        // The row's existingBalance defaults to 0 until the async misic-get-vehicle-debt
        // listener populates it. If the mobile pays before that lands (very common on a
        // fresh park-in) or the async fetch failed silently, payableAmount is charges-only
        // and clearing an actual upstream debt gets wrongly rejected. Fall back to a sync
        // dues lookup in that window so the computed payable reflects reality. Signed-
        // balance convention matches enforceAgainstUpstreamDues: negative = debt owed.
        BigDecimal effectiveBalance = pl.getExistingBalance() == null
                ? BigDecimal.ZERO : pl.getExistingBalance();
        if (pl.getBalanceFetchedAt() == null && pl.getVehicleNumberPlate() != null
                && !pl.getVehicleNumberPlate().isBlank()) {
            BalanceCheckResponse res;
            try {
                res = balanceCheckService.check(BalanceCheckType.VEHICLE, pl.getVehicleNumberPlate());
            } catch (ApplicationException ex) {
                log.warn("payment cap: sync dues lookup for log {} plate {} failed: {} — refusing",
                        parkingLogId, pl.getVehicleNumberPlate(), ex.getCode());
                throw ApplicationException.conflict("PAYMENT_DUES_UNAVAILABLE",
                        "cannot verify vehicle dues right now; try again shortly");
            }
            if (res != null && res.balance() != null) {
                effectiveBalance = res.balance();
                log.info("payment cap: sync dues for log {} plate {} -> {} (async hadn't landed)",
                        parkingLogId, pl.getVehicleNumberPlate(), effectiveBalance);
            }
        }

        BigDecimal charges = pl.getParkingCharges() == null ? BigDecimal.ZERO : pl.getParkingCharges();
        BigDecimal payable = charges.subtract(effectiveBalance);
        if (payable.signum() < 0) payable = BigDecimal.ZERO;

        if (payable.signum() == 0) {
            throw ApplicationException.badRequest("PAYMENT_OVERPAYMENT_NOT_ALLOWED",
                    "parking log " + parkingLogId + " has nothing left to pay; prepayment is disabled");
        }
        if (amount.compareTo(payable) > 0) {
            throw ApplicationException.badRequest("PAYMENT_OVERPAYMENT_NOT_ALLOWED",
                    "amount " + amount + " exceeds payable " + payable + " on parking log " + parkingLogId +
                            "; prepayment is disabled");
        }
    }

    private void enforceAgainstUpstreamDues(String destinationRef, BigDecimal amount) {
        if (destinationRef == null || destinationRef.isBlank()) {
            // No plate to check against — accept (CASH without parkingLogId AND without plate is
            // an operator correction, not a customer payment).
            return;
        }
        BalanceCheckResponse res;
        try {
            res = balanceCheckService.check(BalanceCheckType.VEHICLE, destinationRef);
        } catch (ApplicationException ex) {
            // Upstream debt service failed; keep the check pessimistic — refuse rather than
            // risk accepting an over-payment during a partial outage.
            log.warn("payment cap: upstream dues check for {} failed: {} — refusing", destinationRef, ex.getCode());
            throw ApplicationException.conflict("PAYMENT_DUES_UNAVAILABLE",
                    "cannot verify vehicle dues right now; try again shortly");
        }
        BigDecimal signedBalance = res.balance();
        if (signedBalance == null || signedBalance.signum() >= 0) {
            // Zero or credit — vehicle has nothing to clear, so any payment would be prepayment.
            throw ApplicationException.badRequest("PAYMENT_OVERPAYMENT_NOT_ALLOWED",
                    "vehicle " + destinationRef + " has no outstanding dues; prepayment is disabled");
        }
        BigDecimal debt = signedBalance.abs();
        if (amount.compareTo(debt) > 0) {
            throw ApplicationException.badRequest("PAYMENT_OVERPAYMENT_NOT_ALLOWED",
                    "amount " + amount + " exceeds outstanding dues " + debt +
                            " for vehicle " + destinationRef + "; prepayment is disabled");
        }
    }
}
