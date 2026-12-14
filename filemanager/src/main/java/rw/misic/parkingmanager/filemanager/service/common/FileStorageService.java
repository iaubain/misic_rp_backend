package rw.misic.parkingmanager.filemanager.service.common;

import org.apache.tika.Tika;
import org.apache.tika.metadata.HttpHeaders;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.mime.MimeTypeException;
import org.apache.tika.mime.MimeTypes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.filemanager.config.FileManagerProperties;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;

import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;

/**
 * Filesystem-backed storage. Spools uploads through a temp file (streaming), computes sha256
 * on the way, sniffs MIME via Tika, and atomically renames into place (same-filesystem move
 * so no byte copy).
 */
@Component
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);
    private static final String STORAGE_SCHEME = "local:";

    private final FileManagerProperties props;
    private final Tika tika = new Tika();
    private final MimeTypes mimeTypes = MimeTypes.getDefaultMimeTypes();

    public FileStorageService(FileManagerProperties props) {
        this.props = props;
    }

    @PostConstruct
    void init() throws IOException {
        Files.createDirectories(Path.of(props.getStorageRoot()));
        Files.createDirectories(Path.of(props.getTempDir()));
        log.info("file storage ready — root={}, tempDir={}", props.getStorageRoot(), props.getTempDir());
    }

    /** Stream → temp file, digest, size-check. Returns the spooled context for the caller to
     *  finalise once allow-list + dedup checks pass. */
    public Spool spoolToTemp(InputStream in, long declaredSize) {
        try {
            Path temp = Files.createTempFile(Path.of(props.getTempDir()), "fm-", ".part");
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            long total = 0;
            byte[] buf = new byte[64 * 1024];
            try (var out = Files.newOutputStream(temp)) {
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > props.getMaxSizeBytes()) {
                        tryDelete(temp);
                        throw new ApplicationException(413, "FILE_TOO_LARGE",
                                "upload exceeds max " + props.getMaxSizeBytes() + " bytes");
                    }
                    sha.update(buf, 0, n);
                    out.write(buf, 0, n);
                }
            }
            String sha256 = HexFormat.of().formatHex(sha.digest());
            return new Spool(temp, total, sha256);
        } catch (IOException ex) {
            throw new ApplicationException(500, "FILE_SPOOL_FAILED",
                    "could not spool upload: " + ex.getMessage());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public String detectMime(Path path, String originalName, String declaredMime) {
        Metadata md = new Metadata();
        if (originalName != null && !originalName.isBlank()) {
            md.set(TikaCoreProperties.RESOURCE_NAME_KEY, originalName);
        }
        if (declaredMime != null && !declaredMime.isBlank()) {
            md.set(HttpHeaders.CONTENT_TYPE, declaredMime);
        }
        try (InputStream in = Files.newInputStream(path)) {
            return tika.detect(in, md);
        } catch (IOException ex) {
            log.warn("tika detect failed on {}: {}", path, ex.getMessage());
            return declaredMime != null ? declaredMime : "application/octet-stream";
        }
    }

    public String extensionFor(String mime, String originalName) {
        if (originalName != null) {
            int dot = originalName.lastIndexOf('.');
            if (dot >= 0 && dot < originalName.length() - 1) {
                String ext = originalName.substring(dot + 1).toLowerCase();
                if (ext.matches("[a-z0-9]{1,15}")) return ext;
            }
        }
        try {
            String fromTika = mimeTypes.forName(mime).getExtension();
            if (fromTika != null && !fromTika.isBlank()) {
                return fromTika.startsWith(".") ? fromTika.substring(1) : fromTika;
            }
        } catch (MimeTypeException ignored) {
            // Fall through
        }
        return "bin";
    }

    /** Move the temp file into its final location under {@code storageRoot/yyyy/MM/<id>}.
     *  Returns the logical {@code storage_uri}. Atomic on the same filesystem. */
    public String finaliseTo(Path temp, String id) {
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        Path dir = Path.of(props.getStorageRoot(),
                String.valueOf(today.getYear()),
                String.format("%02d", today.getMonthValue()));
        try {
            Files.createDirectories(dir);
            Path dest = dir.resolve(id);
            Files.move(temp, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            String relative = today.getYear() + "/" + String.format("%02d", today.getMonthValue()) + "/" + id;
            return STORAGE_SCHEME + relative;
        } catch (IOException ex) {
            tryDelete(temp);
            throw new ApplicationException(500, "FILE_PERSIST_FAILED",
                    "could not finalise upload: " + ex.getMessage());
        }
    }

    /** Resolve a logical storage_uri back to a concrete filesystem path. */
    public Path resolve(String storageUri) {
        if (storageUri == null) {
            throw new ApplicationException(500, "FILE_STORAGE_URI_MISSING", "asset has no storage uri");
        }
        if (!storageUri.startsWith(STORAGE_SCHEME)) {
            throw new ApplicationException(500, "FILE_STORAGE_UNSUPPORTED",
                    "unsupported storage scheme: " + storageUri);
        }
        return Path.of(props.getStorageRoot(), storageUri.substring(STORAGE_SCHEME.length()));
    }

    public void delete(String storageUri) {
        try {
            Files.deleteIfExists(resolve(storageUri));
        } catch (IOException ex) {
            log.warn("could not delete bytes for {}: {}", storageUri, ex.getMessage());
        }
    }

    public void tryDelete(Path p) {
        try {
            Files.deleteIfExists(p);
        } catch (IOException ignored) {
            // best effort
        }
    }

    public record Spool(Path temp, long size, String sha256) {}
}
