package rw.misic.parkingmanager.filemanager.models.common;

/**
 * Lifecycle of a single file's virus scan.
 *
 * <ul>
 *   <li>{@code SKIPPED} — scanner disabled or absent; file is immediately readable.</li>
 *   <li>{@code PENDING} — scanner enabled, waiting on async verdict. Downloads blocked (423).</li>
 *   <li>{@code CLEAN} — verdict positive, readable.</li>
 *   <li>{@code INFECTED} — verdict negative, downloads refused (403).</li>
 *   <li>{@code FAILED} — scanner errored. Treated as PENDING (block) until operator intervenes.</li>
 * </ul>
 */
public enum FileScanStatus {
    SKIPPED,
    PENDING,
    CLEAN,
    INFECTED,
    FAILED
}
