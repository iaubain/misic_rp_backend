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
import rw.misic.parkingmanager.payment.models.common.InitiatePaymentRequest;
import rw.misic.parkingmanager.payment.models.common.PaymentStatus;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentMethod;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PaymentMethodReadRepository;
import rw.misic.parkingmanager.payment.repository.write.parking_manager.PaymentTransactionWriteRepository;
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

    private final PaymentMethodReadRepository methodRepo;
    private final PaymentTransactionWriteRepository txnRepo;
    private final FormConfigValidator validator;
    private final ContextResolver resolver;
    private final IdentityUtil identity;
    private final IntegrationUtil integration;

    public PaymentInitiator(PaymentMethodReadRepository methodRepo,
                            PaymentTransactionWriteRepository txnRepo,
                            FormConfigValidator validator,
                            ContextResolver resolver,
                            IdentityUtil identity,
                            IntegrationUtil integration) {
        this.methodRepo = methodRepo;
        this.txnRepo = txnRepo;
        this.validator = validator;
        this.resolver = resolver;
        this.identity = identity;
        this.integration = integration;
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

        validator.validate(method.getFormConfig(), request.form());

        // Pre-generate the transaction id so the resolver can surface it as TXN_ID / FORM_OR_AUTO
        // fallback in the same call that sends to upstream. The row saved below pins this id.
        String txnId = UtilIdGenerator.generateUUID();
        Map<String, Object> context = resolver.resolve(method.getFormConfig(), request.form(), session, txnId);

        BigDecimal amount = getAmount(context);
        String destinationRef = pickDestination(context);

        PaymentTransaction txn = new PaymentTransaction();
        txn.setId(txnId);
        txn.setMethodName(method.getName());
        txn.setKind(method.getKind());
        txn.setAmount(amount);
        txn.setCurrency(stringOrNull(context.get("currency")));
        txn.setDestinationRef(destinationRef);
        txn.setUserId(session.userId());
        txn.setStatus(PaymentStatus.PENDING);
        txn.setRequestedAt(new Date());
        txn.setRequestContext(UtilSerializer.toJsonNode(context));
        PaymentTransaction saved = txnRepo.save(txn);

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
            Object statusHint = result.mappedResponse().get("statusHint");
            if (statusHint != null && "301".equals(String.valueOf(statusHint))) {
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
}
