package rw.misic.parkingmanager.payment.service.scheduler;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.integration_util.IntegrationCallResult;
import rw.misic.parkingmanager.integration_util.IntegrationUtil;
import rw.misic.parkingmanager.payment.config.PaymentProperties;
import rw.misic.parkingmanager.payment.models.common.PaymentStatus;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentMethod;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PaymentMethodReadRepository;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PaymentTransactionReadRepository;
import rw.misic.parkingmanager.payment.repository.write.parking_manager.PaymentTransactionWriteRepository;
import rw.misic.parkingmanager.payment.service.common.PaymentInitiator;
import rw.misic.parkingmanager.payment.service.event.PaymentResultPublisher;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Polls {@code PENDING_UPSTREAM} payment transactions and calls each method's check-status
 * integration template to re-classify them. Used when the upstream can't push a callback
 * (or the callback hasn't arrived by now) but exposes a status-check endpoint.
 *
 * <p>Exponential backoff: wait = min(maxWaitMs, initialWaitMs * backoffMultiplier^retryCount).
 * After {@code maxRetries} the transaction flips to FAILED with code
 * {@code CHECK_STATUS_EXHAUSTED}.
 */
@Component
public class PaymentStatusCheckScheduler {

    private static final Logger log = LoggerFactory.getLogger(PaymentStatusCheckScheduler.class);
    private static final String ERR_EXHAUSTED = "CHECK_STATUS_EXHAUSTED";

    private final PaymentTransactionReadRepository readRepo;
    private final PaymentTransactionWriteRepository writeRepo;
    private final PaymentMethodReadRepository methodRepo;
    private final IntegrationUtil integration;
    private final PaymentInitiator initiator;
    private final PaymentResultPublisher publisher;
    private final PaymentProperties props;

    public PaymentStatusCheckScheduler(PaymentTransactionReadRepository readRepo,
                                       PaymentTransactionWriteRepository writeRepo,
                                       PaymentMethodReadRepository methodRepo,
                                       IntegrationUtil integration,
                                       PaymentInitiator initiator,
                                       PaymentResultPublisher publisher,
                                       PaymentProperties props) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.methodRepo = methodRepo;
        this.integration = integration;
        this.initiator = initiator;
        this.publisher = publisher;
        this.props = props;
    }

    @Scheduled(fixedDelayString = "${payment.status-check.scheduler-fixed-delay-ms:30000}",
            initialDelayString = "${payment.status-check.scheduler-fixed-delay-ms:30000}")
    @SchedulerLock(name = "PaymentStatusCheckScheduler.tick",
            lockAtMostFor = "PT5M", lockAtLeastFor = "PT10S")
    public void tick() {
        List<PaymentTransaction> due = readRepo.findDueForStatusCheck(
                PaymentStatus.PENDING_UPSTREAM, new Date(),
                PageRequest.of(0, props.getStatusCheck().getBatchSize()));
        if (due.isEmpty()) return;
        log.info("payment status check: picked {} due row(s)", due.size());
        for (PaymentTransaction t : due) {
            try {
                checkOne(t);
            } catch (Exception ex) {
                log.warn("status check for {} threw: {}", t.getId(), ex.getMessage());
            }
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    protected void checkOne(PaymentTransaction txn) {
        PaymentMethod method = methodRepo.findByName(txn.getMethodName()).orElse(null);
        if (method == null || method.getCheckStatusTemplate() == null
                || method.getCheckStatusTemplate().isBlank()) {
            // Method has no check-status support (or was deleted). Clear the schedule.
            txn.setNextCheckStatusAt(null);
            writeRepo.save(txn);
            return;
        }

        int maxRetries = (int) readLong(method.getCheckStatusConfig(), "maxRetries", 12);
        if (txn.getCheckRetryCount() >= maxRetries) {
            txn.setStatus(PaymentStatus.FAILED);
            txn.setErrorCode(ERR_EXHAUSTED);
            txn.setErrorMessage("check-status retries exhausted after " + txn.getCheckRetryCount() + " attempts");
            txn.setNextCheckStatusAt(null);
            PaymentTransaction saved = writeRepo.save(txn);
            publisher.publish(saved);
            log.warn("payment {} exhausted check-status after {} attempts", saved.getId(), saved.getCheckRetryCount());
            return;
        }

        Map<String, Object> context = buildContext(txn);
        IntegrationCallResult result = integration.invokeSync(method.getCheckStatusTemplate(), context, txn.getId());

        txn.setCheckRetryCount(txn.getCheckRetryCount() + 1);
        txn.setLastCheckStatusAt(new Date());

        PaymentTransaction after = initiator.applyResult(txn, result, method);
        if (after.getStatus() == PaymentStatus.PENDING_UPSTREAM) {
            long initial = readLong(method.getCheckStatusConfig(), "initialWaitMs", 30_000L);
            double mult = readDouble(method.getCheckStatusConfig(), "backoffMultiplier", 1.5);
            long cap = readLong(method.getCheckStatusConfig(), "maxWaitMs", 300_000L);
            long wait = (long) Math.min(cap, initial * Math.pow(mult, after.getCheckRetryCount()));
            after.setNextCheckStatusAt(new Date(System.currentTimeMillis() + wait));
            writeRepo.save(after);
            log.info("payment {} still PENDING_UPSTREAM, next check in {}ms (retry {})",
                    after.getId(), wait, after.getCheckRetryCount());
        } else {
            after.setNextCheckStatusAt(null);
            writeRepo.save(after);
            publisher.publish(after, result == null ? Map.of() : result.mappedResponse());
        }
    }

    private static Map<String, Object> buildContext(PaymentTransaction txn) {
        Map<String, Object> ctx = new LinkedHashMap<>();
        if (txn.getRequestContext() != null) {
            Map<String, Object> original = UtilSerializer.fromJsonNode(txn.getRequestContext(),
                    new TypeReference<>() {});
            if (original != null) ctx.putAll(original);
        }
        // Always expose txn.id + upstreamRef so the check-status template can reference either.
        ctx.put("paymentRef", txn.getId());
        if (txn.getUpstreamRef() != null) ctx.put("upstreamRef", txn.getUpstreamRef());
        return ctx;
    }

    private static long readLong(JsonNode node, String key, long fallback) {
        if (node == null || !node.has(key) || node.get(key).isNull()) return fallback;
        return node.get(key).isIntegralNumber() ? node.get(key).asLong() : fallback;
    }

    private static double readDouble(JsonNode node, String key, double fallback) {
        if (node == null || !node.has(key) || node.get(key).isNull()) return fallback;
        if (node.get(key).isFloatingPointNumber()) return node.get(key).asDouble();
        if (node.get(key).isIntegralNumber()) return node.get(key).asLong();
        return fallback;
    }
}
