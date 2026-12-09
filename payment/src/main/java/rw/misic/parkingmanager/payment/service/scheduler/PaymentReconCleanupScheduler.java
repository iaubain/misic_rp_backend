package rw.misic.parkingmanager.payment.service.scheduler;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.payment.config.PaymentProperties;
import rw.misic.parkingmanager.payment.repository.write.parking_manager.PendingTransactionReconWriteRepository;

import java.util.Date;

/**
 * Housekeeping job — drop {@code pending_transaction_recon} rows whose originating payment is
 * older than the configured expiry. Matched rows are already deleted by the main scheduler at
 * the moment of match; this cleanup catches rows that never matched (upstream never produced a
 * corresponding entry, e.g. the payment really did fail) so the queue doesn't grow without bound.
 */
@Component
@ConditionalOnProperty(value = "payment.recon.enabled", havingValue = "true", matchIfMissing = true)
public class PaymentReconCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(PaymentReconCleanupScheduler.class);

    private final PendingTransactionReconWriteRepository reconWriteRepo;
    private final PaymentProperties props;

    public PaymentReconCleanupScheduler(PendingTransactionReconWriteRepository reconWriteRepo,
                                        PaymentProperties props) {
        this.reconWriteRepo = reconWriteRepo;
        this.props = props;
    }

    @Scheduled(fixedDelayString = "${payment.recon.cleanup-scheduler-fixed-delay-ms:300000}",
            initialDelayString = "${payment.recon.cleanup-scheduler-fixed-delay-ms:300000}")
    @SchedulerLock(name = "PaymentReconCleanupScheduler.tick",
            lockAtMostFor = "PT5M", lockAtLeastFor = "PT10S")
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public void tick() {
        Date cutoff = new Date(System.currentTimeMillis() - props.getRecon().getExpireAfterMs());
        int removed = reconWriteRepo.deleteStale(cutoff);
        if (removed > 0) {
            log.info("recon cleanup: dropped {} stale row(s) older than {}", removed, cutoff);
        }
    }
}
