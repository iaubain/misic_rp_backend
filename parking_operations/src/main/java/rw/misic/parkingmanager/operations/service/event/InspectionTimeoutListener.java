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
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingLogWriteRepository;

import java.time.Duration;
import java.util.Date;

/**
 * Auto-resolves a timed-out inspection.
 *
 * REGULAR timeout: assume vehicle has left → park-out the log, charges computed by the ParkOut listener.
 * VERIFICATION timeout: old user didn't reply → park-out the existing log and promote the pending one.
 */
@Component
public class InspectionTimeoutListener {

    private static final Logger log = LoggerFactory.getLogger(InspectionTimeoutListener.class);

    private final ParkingLogReadRepository readRepo;
    private final ParkingLogWriteRepository writeRepo;
    private final ApplicationEventPublisher events;
    private final ParkingOperationsProperties props;

    public InspectionTimeoutListener(
            ParkingLogReadRepository readRepo,
            ParkingLogWriteRepository writeRepo,
            ApplicationEventPublisher events,
            ParkingOperationsProperties props
    ) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.events = events;
        this.props = props;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW, transactionManager = "parkingManagerWriteTransactionManager")
    public void on(InspectionTimedOutEvent event) {
        ParkingLog target = readRepo.findById(event.parkingLogId()).orElse(null);
        if (target == null) return;

        if (event.kind() == InspectionKind.REGULAR) {
            if (target.getStatus() == ParkingStatus.ONGOING) {
                target.setParkOutTime(new Date());
                target.setStatus(ParkingStatus.COMPLETED);
                writeRepo.save(target);
                events.publishEvent(new ParkOutInitiatedEvent(target.getId()));
                log.info("inspection timeout: regular log {} auto-parked-out", target.getId());
            }
            return;
        }

        // VERIFICATION timeout: park-out the existing, promote the pending
        if (target.getStatus() == ParkingStatus.ONGOING) {
            target.setParkOutTime(new Date());
            target.setStatus(ParkingStatus.COMPLETED);
            writeRepo.save(target);
            events.publishEvent(new ParkOutInitiatedEvent(target.getId()));
        }
        ParkingLog pending = event.pendingParkingLogId() == null ? null
                : readRepo.findById(event.pendingParkingLogId()).orElse(null);
        if (pending != null && pending.getStatus() == ParkingStatus.VERIFICATION_REQUIRED) {
            pending.setStatus(ParkingStatus.ONGOING);
            pending.setNextInspectionDue(new Date(System.currentTimeMillis()
                    + Duration.ofMinutes(props.getInspection().getIntervalMinutes()).toMillis()));
            writeRepo.save(pending);
            events.publishEvent(new ParkInInitiatedEvent(pending.getId(), pending.getVehicleType()));
            log.info("inspection timeout: verification resolved — existing log {} parked-out, pending {} promoted",
                    target.getId(), pending.getId());
        }
    }
}
