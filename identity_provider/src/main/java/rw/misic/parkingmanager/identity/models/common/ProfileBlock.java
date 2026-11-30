package rw.misic.parkingmanager.identity.models.common;

/**
 * Response-side profile — identity + combined display name, mirroring the supervisor
 * shape. {@code userId} is intentionally omitted; it stays in {@code UserSession.userId}
 * for backend correlation only.
 */
public record ProfileBlock(String phoneNumber, String names) {
}
