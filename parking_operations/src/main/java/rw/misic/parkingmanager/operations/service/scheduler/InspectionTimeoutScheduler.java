package rw.misic.parkingmanager.operations.service.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.operations.models.common.InspectionStatus;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingInspectionCall;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingInspectionCallReadRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingInspectionCallWriteRepository;
import rw.misic.parkingmanager.operations.service.event.InspectionTimedOutEvent;

import java.util.Date;
import java.util.List;

/**
 * Finds inspections whose due timestamp has passed with no user response,
 * marks them AUTO_COMPLETED, and fires InspectionTimedOutEvent.
 */
@Component
public class InspectionTimeoutScheduler {

    private static final Logger log = LoggerFactory.getLogger(InspectionTimeoutScheduler.class);

    private final ParkingInspectionCallReadRepository readRepo;
    private final ParkingInspectionCallWriteRepository writeRepo;
    private final ApplicationEventPublisher events;

    public InspectionTimeoutScheduler(
            ParkingInspectionCallReadRepository readRepo,
            ParkingInspectionCallWriteRepository writeRepo,
            ApplicationEventPublisher events
    ) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.events = events;
    }

    @Scheduled(fixedDelayString = "${parking-operations.inspection.timeout-scheduler-fixed-delay-ms:30000}",
            initialDelayString = "${parking-operations.inspection.timeout-scheduler-initial-delay-ms:20000}")
    @SchedulerLock(name = "InspectionTimeoutScheduler.tick", lockAtMostFor = "PT2M", lockAtLeastFor = "PT10S")
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void tick() {
        Date now = new Date();
        List<ParkingInspectionCall> timedOut =
                readRepo.findAllByInspectionStatusAndInspectionDueLessThan(InspectionStatus.ONGOING, now);
        if (timedOut.isEmpty()) return;

        for (ParkingInspectionCall insp : timedOut) {
            insp.setInspectionStatus(InspectionStatus.AUTO_COMPLETED);
            insp.setInspectionMessage("inspection timed out — auto-resolved by scheduler");
            writeRepo.save(insp);
            events.publishEvent(new InspectionTimedOutEvent(
                    insp.getId(), insp.getParkingLogId(), insp.getPendingParkingLogId(), insp.getKind()));
        }
        log.info("inspection-timeout scheduler: auto-resolved {} inspection(s)", timedOut.size());
    }
}
