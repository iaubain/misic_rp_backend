package rw.misic.parkingmanager.identity.service.event;

/**
 * Published when a client asks to log out. The listener marks the session
 * inactive and stamps {@code sessionEnds} — on the same async multicaster
 * that handles authentication cleanup, so logout is fire-and-forget from
 * the request thread's perspective.
 */
public record SessionLogoutEvent(String sessionId) {
}
