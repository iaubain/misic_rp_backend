package rw.misic.parkingmanager.notification.models.common;

/**
 * Lifecycle of a single (message, kind) delivery row:
 * <ul>
 *   <li>{@code PENDING} — inserted, not yet delivered; retry scheduler picks these up.</li>
 *   <li>{@code DELIVERED} — a sender returned success; terminal.</li>
 *   <li>{@code FAILED} — provider refused the message permanently (bad token, auth, malformed payload). Terminal — retry scheduler ignores it; archive scheduler drains it to _arch.</li>
 *   <li>{@code EXHAUSTED} — hit max-attempts on transient failures; terminal.</li>
 * </ul>
 */
public enum NotificationStatus {
    PENDING,
    DELIVERED,
    FAILED,
    EXHAUSTED
}
