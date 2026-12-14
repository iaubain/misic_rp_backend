package rw.misic.parkingmanager.filemanager.models.common;

/**
 * Lifecycle of a single file's post-upload analysis (Tika sniff → allow-mime → virus scan).
 * The POST response returns {@code PENDING}; the async listener flips it to the terminal state.
 *
 * <ul>
 *   <li>{@code PENDING} — bytes on disk, analysis running. Downloads blocked (423).</li>
 *   <li>{@code CLEAN} — all checks passed. Readable.</li>
 *   <li>{@code REJECTED} — MIME not on the allow-list (or similar policy denial). Bytes dropped
 *       if no dedup reference remains; downloads refused (403).</li>
 *   <li>{@code INFECTED} — virus scanner raised. Downloads refused (403).</li>
 *   <li>{@code FAILED} — scanner errored. Treated the same as PENDING (block) until an operator
 *       intervenes; the async listener may retry on later events.</li>
 *   <li>{@code SKIPPED} — kept for back-compat with files written before the async refactor.
 *       Treated as readable.</li>
 * </ul>
 */
public enum FileScanStatus {
    PENDING,
    CLEAN,
    REJECTED,
    INFECTED,
    FAILED,
    SKIPPED
}
