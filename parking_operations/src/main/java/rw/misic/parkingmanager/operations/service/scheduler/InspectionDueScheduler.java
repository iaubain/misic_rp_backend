package rw.misic.parkingmanager.operations.service.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.operations.config.ParkingOperationsProperties;
import rw.misic.parkingmanager.operations.models.common.ParkingStatus;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingLogWriteRepository;
import rw.misic.parkingmanager.operations.service.event.InspectionDueEvent;

import java.time.Duration;
import java.util.Date;
import java.util.List;

/**
 * Picks up to {@code inspection.batch-size} ONGOING parking logs whose
 * {@code next_inspection_due <= now}, bumps their next-due to prevent re-pick,
 * and fires an InspectionDueEvent per log.
 */
@Component
public class InspectionDueScheduler {

    private static final Logger log = LoggerFactory.getLogger(InspectionDueScheduler.class);

    private final ParkingLogReadRepository readRepo;
    private final ParkingLogWriteRepository writeRepo;
    private final ApplicationEventPublisher events;
    private final ParkingOperationsProperties props;

    public InspectionDueScheduler(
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

    @Scheduled(fixedDelayString = "${parking-operations.inspection.scheduler-fixed-delay-ms:30000}",
            initialDelayString = "${parking-operations.inspection.scheduler-initial-delay-ms:15000}")
    @SchedulerLock(name = "InspectionDueScheduler.tick", lockAtMostFor = "PT2M", lockAtLeastFor = "PT10S")
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void tick() {
        Date now = new Date();
        List<ParkingLog> due = readRepo.findDueForInspection(
                ParkingStatus.ONGOING, now,
                PageRequest.of(0, props.getInspection().getBatchSize()));
        if (due.isEmpty()) return;

        Date nextDue = new Date(now.getTime()
                + Duration.ofMinutes(props.getInspection().getIntervalMinutes()).toMillis());

        for (ParkingLog pl : due) {
            pl.setNextInspectionDue(nextDue);
            writeRepo.save(pl);
            events.publishEvent(new InspectionDueEvent(pl.getId(), pl.getVehicleNumberPlate(), now));
        }
        log.info("inspection-due scheduler: picked {} log(s), next-due bumped to {}", due.size(), nextDue);
    }
}
