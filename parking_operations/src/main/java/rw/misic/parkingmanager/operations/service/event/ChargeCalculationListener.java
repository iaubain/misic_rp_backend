package rw.misic.parkingmanager.operations.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingLogWriteRepository;
import rw.misic.parkingmanager.operations.service.common.ChargeCalculator;

/**
 * Safety-net listener — primary path is the synchronous calc inside
 * {@code ParkingLogServiceImpl.parkOut}, which stamps the entity before the response returns.
 * This listener covers the two fallback paths that re-fire {@link ParkOutInitiatedEvent}
 * without re-entering the service method:
 * <ul>
 *   <li>{@code ParkOutReconScheduler} — backfills logs whose compute was somehow skipped.</li>
 *   <li>{@code InspectionResolutionListener} — when an inspection resolves as "out of parking"
 *       it stamps park-out time + status on the log and re-fires this event.</li>
 * </ul>
 *
 * <p>Idempotent via {@link ChargeCalculator#applyIfMissing} — a log with {@code parkingChargeId}
 * already set is a no-op here.
 */
@Component
public class ChargeCalculationListener {

    private static final Logger log = LoggerFactory.getLogger(ChargeCalculationListener.class);

    private final ParkingLogWriteRepository writeRepo;
    private final ChargeCalculator chargeCalculator;
    private final ApplicationEventPublisher events;

    public ChargeCalculationListener(
            ParkingLogWriteRepository writeRepo,
            ChargeCalculator chargeCalculator,
            ApplicationEventPublisher events
    ) {
        this.writeRepo = writeRepo;
        this.chargeCalculator = chargeCalculator;
        this.events = events;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW, transactionManager = "parkingManagerWriteTransactionManager")
    public void on(ParkOutInitiatedEvent event) {
        ParkingLog pl = writeRepo.findById(event.parkingLogId()).orElse(null);
        if (pl == null) {
            log.warn("ParkOutInitiated[{}]: log not found — nothing to compute", event.parkingLogId());
            return;
        }
        boolean stamped = chargeCalculator.applyIfMissing(pl);
        if (!stamped) {
            log.debug("ParkOutInitiated[{}]: charges already present — skipping", event.parkingLogId());
            return;
        }
        writeRepo.save(pl);
        events.publishEvent(new ChargeCalculatedEvent(pl.getId(), pl.getParkUnitSpent(), pl.getParkingCharges()));
        log.info("ParkOut recon[{}]: units={}, charges={}", pl.getId(), pl.getParkUnitSpent(), pl.getParkingCharges());
    }
}
