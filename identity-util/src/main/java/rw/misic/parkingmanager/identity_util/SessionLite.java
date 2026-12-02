package rw.misic.parkingmanager.identity_util;

/**
 * Safe projection of a {@code UserSession} that cross-module consumers get back from
 * {@link IdentityUtil}. Carries just what callers typically need and nothing that would
 * leak through a serializer if accidentally echoed on an API response. {@code firebaseToken}
 * IS included here because the only call sites are in-JVM callers that need it to dispatch
 * notifications; the API boundary keeps the token hidden via
 * {@code @JsonProperty(WRITE_ONLY)} on the entity side.
 */
public record SessionLite(
        String  sessionId,
        String  userId,
        Integer roleId,
        String  roleName,
        String  names,
        String  phoneNumber,
        boolean active,
        String  firebaseToken
) {
}
