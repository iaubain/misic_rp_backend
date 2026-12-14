package rw.misic.parkingmanager.filemanager.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.filemanager.models.common.FileScanStatus;
import rw.misic.parkingmanager.filemanager.models.database.parking_manager.FileAsset;
import rw.misic.parkingmanager.filemanager.repository.write.parking_manager.FileAssetWriteRepository;
import rw.misic.parkingmanager.filemanager.service.common.FileStorageService;
import rw.misic.parkingmanager.filemanager.service.sanitize.VirusScanner;

import java.nio.file.Path;
import java.util.Date;

/**
 * Always-async virus-scan listener. When the ClamdVirusScanner bean is present (enabled flag),
 * each uploaded file flips PENDING → CLEAN / INFECTED / FAILED on this thread. When the Noop
 * scanner is active we short-circuit without touching the row.
 */
@Component
public class FileScanEventListener {

    private static final Logger log = LoggerFactory.getLogger(FileScanEventListener.class);

    private final FileAssetWriteRepository writeRepo;
    private final FileStorageService storage;
    private final VirusScanner scanner;

    public FileScanEventListener(FileAssetWriteRepository writeRepo,
                                 FileStorageService storage,
                                 VirusScanner scanner) {
        this.writeRepo = writeRepo;
        this.storage = storage;
        this.scanner = scanner;
    }

    @Async
    @EventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public void on(FileUploadedEvent event) {
        if (scanner.verdict() == VirusScanner.Verdict.SKIPPED) {
            return; // Noop path — row already landed as SKIPPED.
        }
        FileAsset asset = writeRepo.findById(event.fileId()).orElse(null);
        if (asset == null) return;
        if (asset.getScanStatus() != FileScanStatus.PENDING) return;

        Path path = storage.resolve(asset.getStorageUri());
        VirusScanner.ScanResult result = scanner.scan(path);
        switch (result.outcome()) {
            case CLEAN -> asset.setScanStatus(FileScanStatus.CLEAN);
            case INFECTED -> asset.setScanStatus(FileScanStatus.INFECTED);
            case FAILED -> asset.setScanStatus(FileScanStatus.FAILED);
        }
        asset.setScanMessage(result.message());
        asset.setScannedAt(new Date());
        writeRepo.save(asset);
        log.info("file {} scan -> {} ({})", asset.getId(), asset.getScanStatus(), result.message());
    }
}
