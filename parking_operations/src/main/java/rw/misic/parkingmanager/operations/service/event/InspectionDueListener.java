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
 * Converts an InspectionDueEvent (fired by the scheduler) into a persisted REGULAR inspection call.
 */
@Component
public class InspectionDueListener {

    private static final Logger log = LoggerFactory.getLogger(InspectionDueListener.class);

    private final ParkingInspectionCallWriteRepository writeRepo;
    private final ApplicationEventPublisher events;
    private final ParkingOperationsProperties props;

    public InspectionDueListener(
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
    public void on(InspectionDueEvent event) {
        Date due = new Date(System.currentTimeMillis()
                + Duration.ofMinutes(props.getInspection().getDueMinutes()).toMillis());

        ParkingInspectionCall insp = new ParkingInspectionCall();
        insp.setParkingLogId(event.parkingLogId());
        insp.setVehicleNumberPlate(event.vehicleNumberPlate());
        insp.setInspectionDue(due);
        insp.setInspectionStatus(InspectionStatus.ONGOING);
        insp.setKind(InspectionKind.REGULAR);
        insp.setInspectionMessage("periodic inspection");
        ParkingInspectionCall saved = writeRepo.save(insp);

        events.publishEvent(new InspectionCreatedEvent(saved.getId(), saved.getParkingLogId(), InspectionKind.REGULAR));
        log.info("regular inspection[{}] created on log {}, due {}",
                saved.getId(), saved.getParkingLogId(), due);
    }
}
