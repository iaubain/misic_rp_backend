package rw.misic.parkingmanager.filemanager.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.filemanager.config.FileManagerProperties;
import rw.misic.parkingmanager.filemanager.models.common.FileScanStatus;
import rw.misic.parkingmanager.filemanager.models.database.parking_manager.FileAsset;
import rw.misic.parkingmanager.filemanager.repository.read.parking_manager.FileAssetReadRepository;
import rw.misic.parkingmanager.filemanager.repository.write.parking_manager.FileAssetWriteRepository;
import rw.misic.parkingmanager.filemanager.service.common.FileStorageService;
import rw.misic.parkingmanager.filemanager.service.sanitize.VirusScanner;

import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Post-response analysis pipeline. Runs on an async pool so the upload controller can free the
 * servlet thread as soon as the bytes are persisted. Three phases:
 *
 * <ol>
 *   <li>Tika sniff → overwrite the row's {@code mimeDetected} / {@code extension} with the
 *       truth (the upload service wrote a client-declared placeholder).</li>
 *   <li>Allow-mime policy — both the client-declared AND Tika-detected MIME must be in the
 *       configured list. Reject → status {@code REJECTED}, bytes dropped if no dedup refs.</li>
 *   <li>Virus scan (if {@link VirusScanner#verdict()} is {@code ACTIVE}) — flips to
 *       {@code CLEAN} / {@code INFECTED} / {@code FAILED}. If the scanner is off we skip
 *       straight to {@code CLEAN}.</li>
 * </ol>
 */
@Component
public class FileScanEventListener {

    private static final Logger log = LoggerFactory.getLogger(FileScanEventListener.class);

    private final FileAssetReadRepository readRepo;
    private final FileAssetWriteRepository writeRepo;
    private final FileStorageService storage;
    private final VirusScanner scanner;
    private final FileManagerProperties props;

    public FileScanEventListener(FileAssetReadRepository readRepo,
                                 FileAssetWriteRepository writeRepo,
                                 FileStorageService storage,
                                 VirusScanner scanner,
                                 FileManagerProperties props) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.storage = storage;
        this.scanner = scanner;
        this.props = props;
    }

    @Async("fileManagerAnalysisExecutor")
    @EventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public void on(FileUploadedEvent event) {
        FileAsset asset = writeRepo.findById(event.fileId()).orElse(null);
        if (asset == null) return;
        if (asset.getScanStatus() != FileScanStatus.PENDING) return;

        Path path = storage.resolve(asset.getStorageUri());

        // --- 1) Tika sniff ----------------------------------------------------------------
        String detected = storage.detectMime(path, asset.getOriginalName(), asset.getMimeDeclared());
        asset.setMimeDetected(detected);
        asset.setExtension(storage.extensionFor(detected, asset.getOriginalName()));

        // --- 2) Allow-mime policy ---------------------------------------------------------
        String policyDenyReason = checkAllowMimes(asset.getMimeDeclared(), detected);
        if (policyDenyReason != null) {
            asset.setScanStatus(FileScanStatus.REJECTED);
            asset.setScanMessage(policyDenyReason);
            asset.setScannedAt(new Date());
            writeRepo.save(asset);
            // Drop bytes if no other live row shares them.
            long refs = readRepo.countLiveRefsToStorageExcluding(asset.getStorageUri(), asset.getId());
            if (refs == 0) storage.delete(asset.getStorageUri());
            log.info("file {} REJECTED: {}", asset.getId(), policyDenyReason);
            return;
        }

        // --- 3) Virus scan ----------------------------------------------------------------
        if (scanner.verdict() != VirusScanner.Verdict.ACTIVE) {
            asset.setScanStatus(FileScanStatus.CLEAN);
            asset.setScanMessage("mime-ok; scanner disabled");
            asset.setScannedAt(new Date());
            writeRepo.save(asset);
            log.debug("file {} CLEAN (no scanner)", asset.getId());
            return;
        }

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

    /** Null = allowed; non-null = reject reason. */
    private String checkAllowMimes(String declared, String detected) {
        List<String> allow = props.getAllowMimes();
        if (allow == null || allow.isEmpty()) return null;
        if (declared != null && !declared.isBlank()
                && !allow.contains(declared.toLowerCase(Locale.ROOT))) {
            return "declared Content-Type '" + declared + "' is not allowed";
        }
        if (detected != null && !allow.contains(detected.toLowerCase(Locale.ROOT))) {
            return "detected MIME '" + detected + "' is not allowed";
        }
        return null;
    }
}
