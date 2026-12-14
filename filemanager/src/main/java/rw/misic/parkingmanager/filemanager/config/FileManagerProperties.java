package rw.misic.parkingmanager.filemanager.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConfigurationProperties(prefix = "filemanager")
@Getter
@Setter
public class FileManagerProperties {

    /** 100MB default cap on a single upload. */
    private long maxSizeBytes = 104_857_600L;

    /** Root of the on-disk storage tree. Files land at {@code <root>/<yyyy>/<MM>/<uuid>}. */
    private String storageRoot = "/var/lib/parkingmanager/files";

    /** Temp area for streaming + digesting before atomic move. Same filesystem as storageRoot
     *  so the move is a rename syscall (no byte copy). */
    private String tempDir = "/var/lib/parkingmanager/files/_tmp";

    /** Dedup by sha256. When true, a second upload with the same bytes reuses storageUri
     *  (new metadata row, same on-disk file). */
    private boolean dedupEnabled = true;

    /** Allowed MIME types. Declared AND detected must both be in this list. Empty = allow-all. */
    private List<String> allowMimes = List.of(
            "application/vnd.android.package-archive",
            "application/pdf",
            "image/jpeg",
            "image/png",
            "image/webp",
            "image/gif",
            "text/plain",
            "application/zip",
            "application/octet-stream"
    );

    private Upload upload = new Upload();
    private Scanner scanner = new Scanner();
    private Gc gc = new Gc();
    private Access access = new Access();

    @Getter @Setter
    public static class Upload {
        /** Max concurrent in-flight uploads per user. */
        private int maxConcurrentPerUser = 4;
        /** How long to wait for a slot before rejecting with UPLOAD_CONCURRENCY_EXCEEDED. */
        private long acquireTimeoutMs = 5_000;
    }

    @Getter @Setter
    public static class Scanner {
        /** Always-async when enabled; the upload response returns {@code PENDING} and the
         *  scanner flips the row once the verdict lands. */
        private boolean enabled = false;
        private String host = "clamd";
        private int port = 3310;
        /** Socket connect + read timeouts for one scan. */
        private int connectTimeoutMs = 5_000;
        private int readTimeoutMs = 60_000;
    }

    @Getter @Setter
    public static class Gc {
        /** Daily at 03:00 Kigali by default. */
        private String cron = "0 0 3 * * *";
        /** Soft-deleted rows older than this get hard-purged on the next GC tick. */
        private long retentionMs = 30L * 24 * 3600 * 1000;
        /** Max rows processed per tick. */
        private int batchSize = 500;
    }

    /**
     * Access matrix for {@code PRIVATE} files (and the unauth path to PUBLIC files). Matched by
     * {@code roleId}; a {@code null} role id matches the unauthenticated path. Falls back to
     * "deny" when no rule matches the caller's role.
     */
    @Getter @Setter
    public static class Access {
        private List<Rule> rules = List.of(
                new Rule(null, true,  false, false),  // unauthenticated: only PUBLIC
                new Rule(4,    true,  true,  false),  // conductor: PUBLIC + own
                new Rule(2,    true,  true,  false),  // supervisor (placeholder): PUBLIC + own
                new Rule(1,    true,  true,  true)    // admin (placeholder): everything
        );
    }

    @Getter @Setter
    public static class Rule {
        private Integer roleId;
        private boolean allowPublic;
        private boolean allowOwn;
        private boolean allowAnyPrivate;

        public Rule() {}
        public Rule(Integer roleId, boolean allowPublic, boolean allowOwn, boolean allowAnyPrivate) {
            this.roleId = roleId;
            this.allowPublic = allowPublic;
            this.allowOwn = allowOwn;
            this.allowAnyPrivate = allowAnyPrivate;
        }
    }
}
