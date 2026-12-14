package rw.misic.parkingmanager.filemanager.service.sanitize;

import java.nio.file.Path;

/**
 * Plug-and-play virus scanner. The noop impl stays active by default so the pipeline works
 * without ClamAV; flipping {@code filemanager.scanner.enabled=true} activates the Clamd impl.
 */
public interface VirusScanner {

    Verdict verdict();

    ScanResult scan(Path path);

    enum Verdict {
        /** Scanner is disabled — files are stamped SKIPPED and immediately readable. */
        SKIPPED,
        /** Scanner is enabled and will produce CLEAN/INFECTED/FAILED verdicts asynchronously. */
        ACTIVE
    }

    record ScanResult(Outcome outcome, String message) {
        public enum Outcome { CLEAN, INFECTED, FAILED }
    }
}
