package rw.misic.parkingmanager.filemanager.service.scheduler;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.filemanager.config.FileManagerProperties;
import rw.misic.parkingmanager.filemanager.models.database.parking_manager.FileAsset;
import rw.misic.parkingmanager.filemanager.repository.read.parking_manager.FileAssetReadRepository;
import rw.misic.parkingmanager.filemanager.repository.write.parking_manager.FileAssetWriteRepository;
import rw.misic.parkingmanager.filemanager.service.common.FileStorageService;

import java.util.Date;
import java.util.List;

/**
 * Daily sweep. For each soft-deleted row past the retention window:
 *  1. Count other non-deleted rows that still reference the same storage_uri (dedup).
 *  2. If none → delete the bytes from disk.
 *  3. Hard-delete the metadata row.
 *
 * Cron defaults to 03:00 Kigali; retention + batch size configurable.
 */
@Component
public class FileAssetGcScheduler {

    private static final Logger log = LoggerFactory.getLogger(FileAssetGcScheduler.class);

    private final FileAssetReadRepository readRepo;
    private final FileAssetWriteRepository writeRepo;
    private final FileStorageService storage;
    private final FileManagerProperties props;

    public FileAssetGcScheduler(FileAssetReadRepository readRepo,
                                FileAssetWriteRepository writeRepo,
                                FileStorageService storage,
                                FileManagerProperties props) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.storage = storage;
        this.props = props;
    }

    @Scheduled(cron = "${filemanager.gc.cron:0 0 3 * * *}", zone = "Africa/Kigali")
    @SchedulerLock(name = "FileAssetGcScheduler.tick",
            lockAtMostFor = "PT10M", lockAtLeastFor = "PT30S")
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public void tick() {
        Date cutoff = new Date(System.currentTimeMillis() - props.getGc().getRetentionMs());
        List<FileAsset> purgeable = writeRepo.findPurgeable(cutoff);
        if (purgeable.isEmpty()) return;

        int limit = Math.max(1, props.getGc().getBatchSize());
        int processed = 0;
        int bytesDeleted = 0;
        for (FileAsset row : purgeable) {
            if (processed >= limit) break;
            long refs = readRepo.countLiveRefsToStorageExcluding(row.getStorageUri(), row.getId());
            if (refs == 0) {
                storage.delete(row.getStorageUri());
                bytesDeleted++;
            }
            writeRepo.delete(row);
            processed++;
        }
        log.info("file gc: purged {} row(s), deleted bytes for {} ({} skipped due to dedup refs)",
                processed, bytesDeleted, processed - bytesDeleted);
    }
}
