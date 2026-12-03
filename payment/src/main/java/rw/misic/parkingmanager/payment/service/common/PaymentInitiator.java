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
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;

import java.math.BigDecimal;
import java.util.Date;
import java.util.Map;

/**
 * Orchestrates: validate form → resolve context → create PENDING transaction → delegate to
 * integrations module (async or sync). The async path produces a {@code DomainEvent<IntegrationCallResult>}
 * that {@link PaymentResultListener} consumes to flip the transaction. The sync path updates
 * the transaction inline and returns the final state.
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

        validator.validate(method.getFormConfig(), request.form());

        SessionLite session = callerSessionId == null ? null
                : identity.findSession(callerSessionId).orElse(null);

        Map<String, Object> context = resolver.resolve(method.getFormConfig(), request.form(), session);

        BigDecimal amount = pickAmount(context);
        String destinationRef = pickDestination(context);

        PaymentTransaction txn = new PaymentTransaction();
        txn.setMethodName(method.getName());
        txn.setKind(method.getKind());
        txn.setAmount(amount);
        txn.setCurrency(stringOrNull(context.get("currency")));
        txn.setDestinationRef(destinationRef);
        txn.setUserId(session != null ? session.userId() : stringOrNull(context.get("userId")));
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

        boolean sync = "SYNC".equalsIgnoreCase(request.mode());
        if (sync) {
            IntegrationCallResult result = integration.invokeSync(method.getIntegrationTemplate(), context, saved.getId());
            return applyResult(saved, result);
        }
        integration.invokeAsync(method.getIntegrationTemplate(), context, saved.getId());
        log.info("payment {} dispatched to {} (correlationId={})",
                saved.getId(), method.getIntegrationTemplate(), saved.getId());
        return saved;
    }

    /** Called by the sync path and by the result listener. Idempotent on repeated terminal results. */
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public PaymentTransaction applyResult(PaymentTransaction txn, IntegrationCallResult result) {
        if (txn.getStatus() == PaymentStatus.SUCCESS || txn.getStatus() == PaymentStatus.FAILED) {
            return txn;
        }
        if (result == null) {
            txn.setStatus(PaymentStatus.PENDING_UPSTREAM);
            return txnRepo.save(txn);
        }
        txn.setRespondedAt(new Date());
        if (result.mappedResponse() != null && !result.mappedResponse().isEmpty()) {
            txn.setMappedResponse(UtilSerializer.toJsonNode(result.mappedResponse()));
            Object ref = result.mappedResponse().get("upstreamRef");
            if (ref != null) txn.setUpstreamRef(String.valueOf(ref));
            Object statusHint = result.mappedResponse().get("statusHint");
            if (statusHint != null && "301".equals(String.valueOf(statusHint))) {
                txn.setStatus(PaymentStatus.PENDING_UPSTREAM);
                return txnRepo.save(txn);
            }
        }
        if (result.success()) {
            txn.setStatus(PaymentStatus.SUCCESS);
        } else {
            txn.setStatus(PaymentStatus.FAILED);
            txn.setErrorCode(result.errorCode());
            txn.setErrorMessage(result.errorMessage());
        }
        return txnRepo.save(txn);
    }

    private static BigDecimal pickAmount(Map<String, Object> ctx) {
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
