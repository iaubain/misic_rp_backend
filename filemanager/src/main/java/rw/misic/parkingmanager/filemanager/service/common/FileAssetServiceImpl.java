package rw.misic.parkingmanager.filemanager.service.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import rw.misic.parkingmanager.filemanager.config.FileManagerProperties;
import rw.misic.parkingmanager.filemanager.models.common.FileAssetDto;
import rw.misic.parkingmanager.filemanager.models.common.FileScanStatus;
import rw.misic.parkingmanager.filemanager.models.common.FileVisibility;
import rw.misic.parkingmanager.filemanager.models.common.PatchFileRequest;
import rw.misic.parkingmanager.filemanager.models.database.parking_manager.FileAsset;
import rw.misic.parkingmanager.filemanager.repository.read.parking_manager.FileAssetReadRepository;
import rw.misic.parkingmanager.filemanager.repository.write.parking_manager.FileAssetWriteRepository;
import rw.misic.parkingmanager.filemanager.service.event.FileUploadedEvent;
import rw.misic.parkingmanager.identity_util.IdentityUtil;
import rw.misic.parkingmanager.identity_util.SessionLite;
import rw.misic.parkingmanager.utilities.UtilIdGenerator;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.exception.ResourceNotFoundException;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Date;
import java.util.Optional;

@Service
public class FileAssetServiceImpl implements FileAssetService {

    private static final Logger log = LoggerFactory.getLogger(FileAssetServiceImpl.class);

    private final FileAssetReadRepository readRepo;
    private final FileAssetWriteRepository writeRepo;
    private final FileStorageService storage;
    private final UploadGate uploadGate;
    private final AccessMatrixResolver access;
    private final IdentityUtil identity;
    private final ApplicationEventPublisher events;
    private final FileManagerProperties props;

    public FileAssetServiceImpl(FileAssetReadRepository readRepo,
                                FileAssetWriteRepository writeRepo,
                                FileStorageService storage,
                                UploadGate uploadGate,
                                AccessMatrixResolver access,
                                IdentityUtil identity,
                                ApplicationEventPublisher events,
                                FileManagerProperties props) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.storage = storage;
        this.uploadGate = uploadGate;
        this.access = access;
        this.identity = identity;
        this.events = events;
        this.props = props;
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public FileAssetDto upload(String sessionId, MultipartFile file,
                               FileVisibility visibility, JsonNode labels) {
        SessionLite session = requireSession(sessionId);
        requireNonEmpty(file);

        uploadGate.acquire(session.userId());
        FileStorageService.Spool spool = null;
        try {
            // Spool + digest in one pass. This is the unavoidable sync cost — we have to
            // receive the body before we can hand back an id.
            spool = storage.spoolToTemp(openStream(file), file.getSize());

            // Dedup — if the same sha256 is already on disk, reuse its storage_uri and drop the
            // temp. New metadata row per upload keeps owner / visibility / labels independent.
            // Inherit the dedup target's mime_detected + scan_status so the new row is usable
            // immediately (bytes were already analysed on the first upload).
            Optional<FileAsset> existing = props.isDedupEnabled()
                    ? readRepo.findFirstLiveBySha256(spool.sha256())
                    : Optional.empty();

            String storageUri;
            String mimeDetected;
            String extension;
            FileScanStatus initialStatus;
            if (existing.isPresent()) {
                FileAsset ref = existing.get();
                storageUri = ref.getStorageUri();
                mimeDetected = ref.getMimeDetected();
                extension = ref.getExtension();
                initialStatus = ref.getScanStatus() == null ? FileScanStatus.PENDING : ref.getScanStatus();
                storage.tryDelete(spool.temp());
            } else {
                // New bytes — write them now, defer Tika + allow-mime + virus scan to the
                // async listener so this handler frees the servlet thread as soon as the
                // response is written. mimeDetected / extension are best-effort placeholders
                // from the client-declared values; the listener overwrites with Tika truth.
                String id = UtilIdGenerator.generateUUID();
                storageUri = storage.finaliseTo(spool.temp(), id);
                mimeDetected = file.getContentType() == null ? "application/octet-stream"
                        : file.getContentType();
                extension = storage.extensionFor(mimeDetected, file.getOriginalFilename());
                initialStatus = FileScanStatus.PENDING;
            }

            FileAsset row = new FileAsset();
            row.setOriginalName(saneName(file.getOriginalFilename()));
            row.setMimeDeclared(file.getContentType());
            row.setMimeDetected(mimeDetected);
            row.setExtension(extension);
            row.setSizeBytes(spool.size());
            row.setSha256(spool.sha256());
            row.setStorageUri(storageUri);
            row.setOwnerUserId(session.userId());
            row.setVisibility(visibility == null ? FileVisibility.PRIVATE : visibility);
            row.setLabels(labels);
            row.setScanStatus(initialStatus);
            FileAsset saved = writeRepo.save(row);

            if (saved.getScanStatus() == FileScanStatus.PENDING) {
                // Fire for both dedup-miss and dedup-hit-still-pending cases; the listener
                // no-ops on anything already terminal.
                events.publishEvent(new FileUploadedEvent(saved.getId()));
            }
            log.info("file {} uploaded by userId={} (sha256={}, size={}, dedup={}, status={})",
                    saved.getId(), session.userId(), saved.getSha256(),
                    saved.getSizeBytes(), existing.isPresent(), saved.getScanStatus());
            return FileAssetDto.from(saved);
        } finally {
            if (spool != null && spool.temp() != null) storage.tryDelete(spool.temp());
            uploadGate.release(session.userId());
        }
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public FileAssetDto getDetails(String sessionId, String id) {
        FileAsset asset = requireById(id);
        requireReadAccess(sessionId, asset);
        return FileAssetDto.from(asset);
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public FileAssetDto patch(String sessionId, String id, PatchFileRequest req) {
        if (req == null) {
            throw ApplicationException.badRequest("PATCH_BODY_REQUIRED", "patch body is required");
        }
        SessionLite session = requireSession(sessionId);
        FileAsset asset = requireById(id);
        if (!access.canWrite(session, asset)) {
            throw new ApplicationException(403, "FILE_WRITE_FORBIDDEN",
                    "not allowed to edit " + id);
        }
        if (req.originalName() != null && !req.originalName().isBlank()) {
            asset.setOriginalName(saneName(req.originalName()));
        }
        if (req.visibility() != null) {
            asset.setVisibility(req.visibility());
        }
        if (req.labels() != null) {
            asset.setLabels(req.labels());
        }
        return FileAssetDto.from(writeRepo.save(asset));
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public PageResponse<FileAsset> filter(String sessionId, FilterRequest filter) {
        // Access is still enforced per-row at /content and /{id}; filter returns metadata the
        // caller is allowed to see based on their rule. Enforcement at the SQL layer would need
        // predicate injection; for now we filter the DB result in-memory.
        SessionLite session = optionalSession(sessionId);
        PageResponse<FileAsset> page = readRepo.filter(filter == null ? new FilterRequest() : filter);
        java.util.List<FileAsset> filtered = page.getContent().stream()
                .filter(f -> access.canRead(session, f))
                .toList();
        page.setContent(filtered);
        return page;
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public FileAssetDto softDelete(String sessionId, String id) {
        SessionLite session = requireSession(sessionId);
        FileAsset asset = requireById(id);
        if (!access.canWrite(session, asset)) {
            throw new ApplicationException(403, "FILE_WRITE_FORBIDDEN",
                    "not allowed to delete " + id);
        }
        asset.setDeletedAt(new Date());
        return FileAssetDto.from(writeRepo.save(asset));
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public FileAsset requireReadable(String sessionId, String id) {
        FileAsset asset = requireById(id);
        requireReadAccess(sessionId, asset);
        FileScanStatus st = asset.getScanStatus();
        if (st == FileScanStatus.INFECTED) {
            throw new ApplicationException(403, "FILE_INFECTED",
                    "file " + id + " failed virus scan");
        }
        if (st == FileScanStatus.REJECTED) {
            throw new ApplicationException(403, "FILE_REJECTED",
                    "file " + id + " did not pass post-upload analysis");
        }
        if (st == FileScanStatus.PENDING || st == FileScanStatus.FAILED) {
            throw new ApplicationException(423, "FILE_ANALYSIS_IN_PROGRESS",
                    "file " + id + " is still being analysed; try again shortly");
        }
        // CLEAN and legacy SKIPPED fall through as readable.
        return asset;
    }

    // ---------- helpers ----------

    private void requireReadAccess(String sessionId, FileAsset asset) {
        SessionLite session = optionalSession(sessionId);
        if (!access.canRead(session, asset)) {
            throw new ApplicationException(403, "FILE_READ_FORBIDDEN",
                    "not allowed to read " + asset.getId());
        }
    }

    private FileAsset requireById(String id) {
        return readRepo.findById(id).orElseThrow(() ->
                ResourceNotFoundException.of("FileAsset", id));
    }

    private SessionLite requireSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw ApplicationException.unauthorized("SESSION_REQUIRED",
                    "operation requires an authenticated session");
        }
        return identity.findSession(sessionId).orElseThrow(() ->
                ApplicationException.unauthorized("SESSION_INVALID",
                        "session " + sessionId + " not found or inactive"));
    }

    private SessionLite optionalSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return null;
        return identity.findSession(sessionId).orElse(null);
    }

    private void requireNonEmpty(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApplicationException.badRequest("FILE_EMPTY", "file is required and must be non-empty");
        }
        if (file.getSize() > props.getMaxSizeBytes()) {
            throw new ApplicationException(413, "FILE_TOO_LARGE",
                    "file exceeds max " + props.getMaxSizeBytes() + " bytes");
        }
    }

    private static java.io.InputStream openStream(MultipartFile file) {
        try {
            return file.getInputStream();
        } catch (IOException ex) {
            throw ApplicationException.badRequest("FILE_READ_FAILED",
                    "could not read upload stream: " + ex.getMessage());
        }
    }

    /** Strip path separators + control chars from a client-supplied name. */
    private static String saneName(String raw) {
        if (raw == null || raw.isBlank()) return "file";
        String base = raw.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) base = base.substring(slash + 1);
        base = base.replaceAll("[\\x00-\\x1F]", "").trim();
        if (base.isEmpty()) return "file";
        return base.length() > 500 ? base.substring(0, 500) : base;
    }
}
