package rw.misic.parkingmanager.location.service.scheduler;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.location.config.LocationProperties;
import rw.misic.parkingmanager.location.models.database.parking_manager.UserLocation;
import rw.misic.parkingmanager.location.models.database.parking_manager.UserLocationArch;
import rw.misic.parkingmanager.location.repository.read.parking_manager.UserLocationReadRepository;
import rw.misic.parkingmanager.location.repository.write.parking_manager.UserLocationArchWriteRepository;
import rw.misic.parkingmanager.location.repository.write.parking_manager.UserLocationWriteRepository;

import java.util.Date;
import java.util.List;

/**
 * Cron that drains all but the N most recent user_locations rows per device into
 * {@code user_locations_arch}. Default cadence every 30 min; default retention
 * {@code keepPerUser = 5}. Idempotent + batched — each tick copies then hard-
 * deletes per row in its own TX, so a crash mid-sweep just resumes on the next
 * tick.
 */
@Component
public class UserLocationArchiveScheduler {

    private static final Logger log = LoggerFactory.getLogger(UserLocationArchiveScheduler.class);

    private final UserLocationReadRepository     readRepo;
    private final UserLocationWriteRepository    writeRepo;
    private final UserLocationArchWriteRepository archWriteRepo;
    private final LocationProperties             props;

    public UserLocationArchiveScheduler(UserLocationReadRepository readRepo,
                                        UserLocationWriteRepository writeRepo,
                                        UserLocationArchWriteRepository archWriteRepo,
                                        LocationProperties props) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.archWriteRepo = archWriteRepo;
        this.props = props;
    }

    @Scheduled(cron = "${location.archive.cron:0 */30 * * * *}")
    @SchedulerLock(name = "UserLocationArchiveScheduler.run",
            lockAtMostFor = "PT15M", lockAtLeastFor = "PT30S")
    public void run() {
        LocationProperties.Archive cfg = props.getArchive();
        int keep = Math.max(1, cfg.getKeepPerUser());
        int batch = Math.max(1, cfg.getBatchSize());

        int moved = 0;
        while (true) {
            List<UserLocation> candidates = readRepo.findArchiveCandidates(keep, PageRequest.of(0, batch));
            if (candidates.isEmpty()) break;
            for (UserLocation row : candidates) {
                try {
                    archiveOne(row);
                    moved++;
                } catch (Exception ex) {
                    log.warn("failed to archive user_location {}: {}", row.getId(), ex.getMessage());
                }
            }
            if (candidates.size() < batch) break;
        }
        if (moved > 0) log.info("user-location archive: moved {} row(s) to user_locations_arch (keep={}/device)",
                moved, keep);
    }

    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    protected void archiveOne(UserLocation src) {
        UserLocationArch arch = new UserLocationArch();
        arch.setId(src.getId());
        arch.setDeviceSerialNumber(src.getDeviceSerialNumber());
        arch.setSessionId(src.getSessionId());
        arch.setDevice(src.getDevice());
        arch.setLocation(src.getLocation());
        arch.setArchivedAt(new Date());
        arch.setCreatedDate(src.getCreatedDate());
        arch.setUpdatedDate(src.getUpdatedDate());
        arch.setCreatedBy(src.getCreatedBy());
        arch.setUpdatedBy(src.getUpdatedBy());
        archWriteRepo.save(arch);
        writeRepo.deleteById(src.getId());
    }
}
