package rw.misic.parkingmanager.operations.service.scheduler;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.integration_util.IntegrationUtil;
import rw.misic.parkingmanager.operations.config.ParkingOperationsProperties;
import rw.misic.parkingmanager.operations.models.common.ParkingStatus;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingLogWriteRepository;
import rw.misic.parkingmanager.operations.service.event.ParkOutBillingBridge;
import rw.misic.parkingmanager.operations.service.loader.ParkingIntegrationTemplatesSeeder;

import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Last-chance retry for parking logs whose billing never confirmed. Runs 30 minutes before
 * {@link EndOfDayArchiveScheduler} so successful retries get {@code billingRecorded=true}
 * before they're moved to the archive table.
 *
 * <p>Bumps {@code billingRetryCount} and re-fires the integration — result flows through the
 * normal bridge → listener path, so no custom success handling here.
 */
@Component
public class BillingRetryScheduler {

    private static final Logger log = LoggerFactory.getLogger(BillingRetryScheduler.class);

    private final ParkingLogReadRepository readRepo;
    private final ParkingLogWriteRepository writeRepo;
    private final IntegrationUtil integration;
    private final ParkOutBillingBridge billingBridge;
    private final ParkingOperationsProperties props;

    public BillingRetryScheduler(ParkingLogReadRepository readRepo,
                                 ParkingLogWriteRepository writeRepo,
                                 IntegrationUtil integration,
                                 ParkOutBillingBridge billingBridge,
                                 ParkingOperationsProperties props) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.integration = integration;
        this.billingBridge = billingBridge;
        this.props = props;
    }

    /**
     * Fires 30 minutes before the archive scheduler ({@code 0 0 2 * * *}). Config-overridable
     * via {@code parking-operations.billing.scheduler-cron}.
     */
    @Scheduled(cron = "${parking-operations.billing.scheduler-cron:0 30 1 * * *}")
    @SchedulerLock(name = "BillingRetryScheduler.runRetry", lockAtMostFor = "PT20M", lockAtLeastFor = "PT30S")
    public void runRetry() {
        Date olderThan = new Date(System.currentTimeMillis()
                - Duration.ofMinutes(props.getBilling().getPreArchiveRetryAfterMinutes()).toMillis());
        List<ParkingLog> rows = readRepo.findBillingRetryCandidates(
                ParkingStatus.COMPLETED, olderThan,
                PageRequest.of(0, props.getBilling().getPreArchiveRetryBatchSize()));
        if (rows.isEmpty()) {
            log.info("billing retry: no candidates");
            return;
        }
        log.info("billing retry: {} candidate(s)", rows.size());
        for (ParkingLog pl : rows) {
            try {
                retryOne(pl);
            } catch (Exception ex) {
                log.warn("billing retry for {} threw: {}", pl.getId(), ex.getMessage());
            }
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    protected void retryOne(ParkingLog pl) {
        pl.setBillingRetryCount(pl.getBillingRetryCount() + 1);
        writeRepo.save(pl);
        Map<String, Object> ctx = billingBridge.buildContext(pl);
        integration.invokeAsync(ParkingIntegrationTemplatesSeeder.TPL_RECORD_BILLING, ctx, pl.getId());
        log.info("billing retry[{}]: resubmitted (attempt {}, ticket {})",
                pl.getId(), pl.getBillingRetryCount(), pl.getParkingChargeId());
    }
}
