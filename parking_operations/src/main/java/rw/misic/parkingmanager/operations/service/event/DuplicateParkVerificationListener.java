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
import rw.misic.parkingmanager.operations.models.common.InspectionStatus;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingInspectionCall;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingInspectionCallWriteRepository;

import java.time.Duration;
import java.util.Date;

/**
 * When the same plate is parked in twice, create a VERIFICATION inspection on the
 * existing (old) log with a short timeout. The timeout cron is what eventually
 * resolves it if the old user doesn't respond.
 */
@Component
public class DuplicateParkVerificationListener {

    private static final Logger log = LoggerFactory.getLogger(DuplicateParkVerificationListener.class);

    private final ParkingInspectionCallWriteRepository writeRepo;
    private final ApplicationEventPublisher events;
    private final ParkingOperationsProperties props;

    public DuplicateParkVerificationListener(
            ParkingInspectionCallWriteRepository writeRepo,
            ApplicationEventPublisher events,
            ParkingOperationsProperties props
    ) {
        this.writeRepo = writeRepo;
        this.events = events;
        this.props = props;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW, transactionManager = "parkingManagerWriteTransactionManager")
    public void on(DuplicateActiveParkDetectedEvent event) {
        Date due = new Date(System.currentTimeMillis()
                + Duration.ofMinutes(props.getVerification().getTimeoutMinutes()).toMillis());

        ParkingInspectionCall insp = new ParkingInspectionCall();
        insp.setParkingLogId(event.existingParkingLogId());
        insp.setPendingParkingLogId(event.pendingParkingLogId());
        insp.setVehicleNumberPlate(event.vehicleNumberPlate());
        insp.setInspectionDue(due);
        insp.setInspectionStatus(InspectionStatus.ONGOING);
        insp.setKind(InspectionKind.VERIFICATION);
        insp.setInspectionMessage("another conductor is trying to park " + event.vehicleNumberPlate()
                + " — confirm whether it is still with you");
        ParkingInspectionCall saved = writeRepo.save(insp);

        events.publishEvent(new InspectionCreatedEvent(
                saved.getId(), saved.getParkingLogId(), InspectionKind.VERIFICATION));
        log.info("verification[{}] created on log {} (pending={}); due {}",
                saved.getId(), saved.getParkingLogId(), saved.getPendingParkingLogId(), due);
    }
}
