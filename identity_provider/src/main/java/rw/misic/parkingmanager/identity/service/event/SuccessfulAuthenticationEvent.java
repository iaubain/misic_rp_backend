package rw.misic.parkingmanager.identity.service.event;

import java.util.Date;

/**
 * Fired after a {@code UserSession} has been successfully created (i.e. authentication
 * succeeded in an upstream integration and we persisted the session locally).
 * The listener ends every other active session for the same user that started before
 * {@code currentSessionStarts} — enforcing one-session-per-user. Carrying the start
 * timestamp keeps concurrent cleanups race-free: each new session only reaps sessions
 * older than itself, so the newest always survives.
 */
public record SuccessfulAuthenticationEvent(
        String userId,
        String currentSessionId,
        Date currentSessionStarts
) {
}
