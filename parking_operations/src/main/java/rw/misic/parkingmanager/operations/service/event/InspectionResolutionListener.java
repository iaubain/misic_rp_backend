package rw.misic.parkingmanager.operations.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.operations.config.ParkingOperationsProperties;
import rw.misic.parkingmanager.operations.models.common.InspectionKind;
import rw.misic.parkingmanager.operations.models.common.ParkingStatus;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingInspectionCall;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingInspectionCallReadRepository;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingLogWriteRepository;

import java.time.Duration;
import java.util.Date;

/**
 * Reacts to user responses on inspections (regular + verification).
 *
 * REGULAR:
 *   STILL_IN_PARKING  → reschedule next_inspection_due
 *   OUT_OF_PARKING    → fire ParkOutInitiatedEvent on the parking log
 *
 * VERIFICATION (fired against the existing log, {@code pendingParkingLogId} is the new one):
 *   STILL_IN_PARKING  → archive the pending log (status = ARCHIVED_UNVERIFIED)
 *   OUT_OF_PARKING    → park-out the existing log AND promote the pending log to ONGOING
 */
@Component
public class InspectionResolutionListener {

    private static final Logger log = LoggerFactory.getLogger(InspectionResolutionListener.class);

    private final ParkingInspectionCallReadRepository inspectionReadRepo;
    private final ParkingLogReadRepository parkingLogReadRepo;
    private final ParkingLogWriteRepository parkingLogWriteRepo;
    private final ApplicationEventPublisher events;
    private final ParkingOperationsProperties props;

    public InspectionResolutionListener(
            ParkingInspectionCallReadRepository inspectionReadRepo,
            ParkingLogReadRepository parkingLogReadRepo,
            ParkingLogWriteRepository parkingLogWriteRepo,
            ApplicationEventPublisher events,
            ParkingOperationsProperties props
    ) {
        this.inspectionReadRepo = inspectionReadRepo;
        this.parkingLogReadRepo = parkingLogReadRepo;
        this.parkingLogWriteRepo = parkingLogWriteRepo;
        this.events = events;
        this.props = props;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW, transactionManager = "parkingManagerWriteTransactionManager")
    public void on(InspectionActionedEvent event) {
        ParkingInspectionCall insp = inspectionReadRepo.findById(event.inspectionId()).orElse(null);
        if (insp == null) {
            log.warn("InspectionActioned[{}] — inspection vanished, skipping", event.inspectionId());
            return;
        }

        if (insp.getKind() == InspectionKind.REGULAR) {
            handleRegular(insp, event.action());
        } else {
            handleVerification(insp, event.action());
        }
    }

    private void handleRegular(ParkingInspectionCall insp, InspectionActionedEvent.Action action) {
        ParkingLog pl = parkingLogReadRepo.findById(insp.getParkingLogId()).orElse(null);
        if (pl == null) return;
        if (action == InspectionActionedEvent.Action.STILL_IN_PARKING) {
            pl.setNextInspectionDue(new Date(System.currentTimeMillis()
                    + Duration.ofMinutes(props.getInspection().getIntervalMinutes()).toMillis()));
            parkingLogWriteRepo.save(pl);
            log.info("regular inspection resolved STILL — log {} next due {}", pl.getId(), pl.getNextInspectionDue());
            return;
        }
        // OUT_OF_PARKING → treat as park-out
        if (pl.getStatus() == ParkingStatus.ONGOING) {
            pl.setParkOutTime(new Date());
            pl.setStatus(ParkingStatus.COMPLETED);
            parkingLogWriteRepo.save(pl);
            events.publishEvent(new ParkOutInitiatedEvent(pl.getId()));
            log.info("regular inspection resolved OUT — park-out triggered on log {}", pl.getId());
        }
    }

    private void handleVerification(ParkingInspectionCall insp, InspectionActionedEvent.Action action) {
        ParkingLog existing = parkingLogReadRepo.findById(insp.getParkingLogId()).orElse(null);
        ParkingLog pending = insp.getPendingParkingLogId() == null
                ? null
                : parkingLogReadRepo.findById(insp.getPendingParkingLogId()).orElse(null);

        if (action == InspectionActionedEvent.Action.STILL_IN_PARKING) {
            // old user confirms possession → archive the pending record
            if (pending != null && pending.getStatus() == ParkingStatus.VERIFICATION_REQUIRED) {
                pending.setStatus(ParkingStatus.ARCHIVED_UNVERIFIED);
                parkingLogWriteRepo.save(pending);
                log.info("verification resolved STILL — pending log {} archived", pending.getId());
            }
        } else {
            // old user says the car left → park-out the existing, promote the pending
            if (existing != null && existing.getStatus() == ParkingStatus.ONGOING) {
                existing.setParkOutTime(new Date());
                existing.setStatus(ParkingStatus.COMPLETED);
                parkingLogWriteRepo.save(existing);
                events.publishEvent(new ParkOutInitiatedEvent(existing.getId()));
            }
            if (pending != null && pending.getStatus() == ParkingStatus.VERIFICATION_REQUIRED) {
                pending.setStatus(ParkingStatus.ONGOING);
                pending.setNextInspectionDue(new Date(System.currentTimeMillis()
                        + Duration.ofMinutes(props.getInspection().getIntervalMinutes()).toMillis()));
                parkingLogWriteRepo.save(pending);
                events.publishEvent(new ParkInInitiatedEvent(pending.getId(), pending.getVehicleType()));
                log.info("verification resolved OUT — existing log {} parked-out, pending {} promoted",
                        existing == null ? "?" : existing.getId(), pending.getId());
            }
        }
    }
}
