package rw.misic.parkingmanager.operations.service.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.operations.models.common.ParkingStatus;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.service.event.ParkOutInitiatedEvent;

import java.util.List;

/**
 * Re-fires ParkOutInitiatedEvent for completed logs whose charge calculation
 * didn't persist (e.g., the first attempt failed due to a transient DB issue).
 */
@Component
public class ParkOutReconScheduler {

    private static final Logger log = LoggerFactory.getLogger(ParkOutReconScheduler.class);

    private final ParkingLogReadRepository readRepo;
    private final ApplicationEventPublisher events;

    public ParkOutReconScheduler(ParkingLogReadRepository readRepo, ApplicationEventPublisher events) {
        this.readRepo = readRepo;
        this.events = events;
    }

    @Scheduled(fixedDelayString = "${parking-operations.recon.scheduler-fixed-delay-ms:300000}",
            initialDelayString = "${parking-operations.recon.scheduler-initial-delay-ms:60000}")
    @SchedulerLock(name = "ParkOutReconScheduler.tick", lockAtMostFor = "PT5M", lockAtLeastFor = "PT30S")
    public void tick() {
        List<ParkingLog> pending =
                readRepo.findAllByStatusAndParkOutTimeIsNotNullAndParkingChargesIsNull(ParkingStatus.COMPLETED);
        if (pending.isEmpty()) return;
        pending.forEach(pl -> events.publishEvent(new ParkOutInitiatedEvent(pl.getId())));
        log.info("parkout-recon: re-dispatched charge calc for {} log(s)", pending.size());
    }
}
