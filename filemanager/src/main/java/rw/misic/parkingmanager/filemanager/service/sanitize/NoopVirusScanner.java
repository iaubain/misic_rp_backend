package rw.misic.parkingmanager.filemanager.service.sanitize;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

/**
 * Default scanner — active whenever {@code filemanager.scanner.enabled} is absent or false.
 * Reports SKIPPED so uploads land as immediately readable.
 */
@Component
@ConditionalOnProperty(value = "filemanager.scanner.enabled", havingValue = "false", matchIfMissing = true)
public class NoopVirusScanner implements VirusScanner {

    @Override
    public Verdict verdict() {
        return Verdict.SKIPPED;
    }

    @Override
    public ScanResult scan(Path path) {
        return new ScanResult(ScanResult.Outcome.CLEAN, "scanner disabled");
    }
}
