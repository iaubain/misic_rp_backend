package rw.misic.parkingmanager.payment.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.payment.config.PaymentProperties;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PendingDebtRecheck;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PaymentTransactionReadRepository;
import rw.misic.parkingmanager.payment.repository.write.parking_manager.PendingDebtRecheckWriteRepository;
import rw.misic.parkingmanager.payment_util.PaymentRequested;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEventHandler;
import tools.jackson.databind.JsonNode;

import java.util.Date;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Listens to {@code payment.request.processed}. When a transaction lands in SUCCESS AND it's
 * attached to a parking log (via {@code request_context.parkingLogId}), inserts a
 * {@link PendingDebtRecheck} row scheduled 40-60s out. The scheduler picks it up, confirms the
 * log is still ONGOING, and re-fires {@code misic-get-vehicle-debt}. Fire-and-forget.
 *
 * <p>Dedup by {@code parking_log_id} — three rapid payments on the same log produce one recheck
 * (the upsert resets {@code due_at} and {@code attempts}, which is what we want: the latest
 * payment defines the recheck window).
 */
@Component
@ConditionalOnProperty(value = "payment.post-settle-recheck.enabled",
        havingValue = "true", matchIfMissing = true)
public class PostSettleDebtRecheckEnqueuer implements DomainEventHandler<PaymentRequested> {

    private static final Logger log = LoggerFactory.getLogger(PostSettleDebtRecheckEnqueuer.class);

    private final PaymentTransactionReadRepository txnReadRepo;
    private final PendingDebtRecheckWriteRepository recheckRepo;
    private final PaymentProperties props;

    public PostSettleDebtRecheckEnqueuer(PaymentTransactionReadRepository txnReadRepo,
                                         PendingDebtRecheckWriteRepository recheckRepo,
                                         PaymentProperties props) {
        this.txnReadRepo = txnReadRepo;
        this.recheckRepo = recheckRepo;
        this.props = props;
    }

    @Override public Set<String> acceptedTypes() { return Set.of("payment.request.processed"); }
    @Override public Class<PaymentRequested> payloadType() { return PaymentRequested.class; }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public void handle(DomainEvent<PaymentRequested> event) {
        PaymentRequested p = event.data();
        if (p == null || p.status() == null) return;
        if (!"SUCCESS".equalsIgnoreCase(p.status())) return;

        // Pull the parkingLogId from request_context — we deliberately did not widen the event
        // shape to keep payment-util stable.
        PaymentTransaction txn = txnReadRepo.findById(p.transactionId()).orElse(null);
        if (txn == null) return;
        String parkingLogId = parkingLogIdFrom(txn.getRequestContext());
        if (parkingLogId == null || parkingLogId.isBlank()) {
            // Casual pay — no parking log to refresh. Per Q2, skip.
            return;
        }

        PaymentProperties.PostSettleRecheck cfg = props.getPostSettleRecheck();
        long delay = ThreadLocalRandom.current().nextLong(
                Math.max(1, cfg.getMinDelayMs()),
                Math.max(cfg.getMinDelayMs() + 1, cfg.getMaxDelayMs() + 1));
        Date dueAt = new Date(System.currentTimeMillis() + delay);

        PendingDebtRecheck row = recheckRepo.findFirstByParkingLogIdAndDeletedAtIsNull(parkingLogId)
                .orElseGet(PendingDebtRecheck::new);
        row.setParkingLogId(parkingLogId);
        row.setPlate(txn.getDestinationRef());
        row.setDueAt(dueAt);
        row.setAttempts(0); // reset — the newer payment moves the recheck window
        recheckRepo.save(row);

        log.info("enqueued debt recheck for log {} (plate {}) at {} (delay={}ms, payment={})",
                parkingLogId, row.getPlate(), dueAt, delay, p.transactionId());
    }

    private static String parkingLogIdFrom(JsonNode requestContext) {
        if (requestContext == null) return null;
        JsonNode node = requestContext.get("parkingLogId");
        if (node == null || node.isNull()) return null;
        return node.asString();
    }
}
