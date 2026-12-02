package rw.misic.parkingmanager.identity.models.common;

/**
 * Lightweight, serialisable projection of a UserSession for authorisation decisions
 * and in-JVM notification dispatch. Returned by {@code UserSessionLookupService} (cached);
 * carries the fields callers typically need (user identity, role, FCM token).
 *
 * <p>{@code firebaseToken} is included here for the notification pipeline — this record is
 * JVM-local and never reaches HTTP responses (API serialization of the owning entity
 * continues to suppress the token via {@code @JsonProperty(WRITE_ONLY)}).
 */
public record SessionPrincipal(
        String sessionId,
        String userId,
        Integer roleId,
        String roleName,
        String names,
        String phoneNumber,
        boolean active,
        String firebaseToken
) {
}
