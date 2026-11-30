package rw.misic.parkingmanager.identity.models.common;

/**
 * Lightweight, serialisable projection of a UserSession for authorisation decisions.
 * Returned by {@code UserSessionLookupService} (cached), carries only what callers
 * typically need: who the user is, what role they hold.
 */
public record SessionPrincipal(
        String sessionId,
        String userId,
        Integer roleId,
        String roleName,
        String names,
        String phoneNumber,
        boolean active
) {
}
