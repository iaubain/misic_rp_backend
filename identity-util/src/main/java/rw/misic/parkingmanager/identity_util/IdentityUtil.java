package rw.misic.parkingmanager.identity_util;

import java.util.Optional;

/**
 * Cross-module entry point for reading session data. Implemented in {@code identity_provider}
 * and backed by the session cache; callers depend only on this interface + {@link SessionLite},
 * so swapping the implementation (e.g. a federated identity source) leaves consumers untouched.
 */
public interface IdentityUtil {

    Optional<SessionLite> findSession(String sessionId);

    /** Shortcut for the notification pipeline. */
    default Optional<String> findFirebaseToken(String sessionId) {
        return findSession(sessionId)
                .map(SessionLite::firebaseToken)
                .filter(t -> t != null && !t.isBlank());
    }
}
