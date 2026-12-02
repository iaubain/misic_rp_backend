package rw.misic.parkingmanager.identity.service.common;

import org.springframework.stereotype.Service;
import rw.misic.parkingmanager.identity.models.common.SessionPrincipal;
import rw.misic.parkingmanager.identity_util.IdentityUtil;
import rw.misic.parkingmanager.identity_util.SessionLite;

import java.util.Optional;

/**
 * Backs {@link IdentityUtil} with the cached {@link UserSessionLookupService}, so cross-module
 * consumers get O(1) lookups after first touch. Cache eviction is handled by:
 * <ul>
 *   <li>{@link UserSessionLogoutListener} on {@code SessionLogoutEvent} / {@code /sessions/:id/kill}</li>
 *   <li>{@link UserSessionServiceImpl#updateFirebaseToken} after rotating the token</li>
 *   <li>{@link UserSessionCleanupListener} on {@code SuccessfulAuthenticationEvent} (one session per user)</li>
 * </ul>
 */
@Service
public class IdentityUtilImpl implements IdentityUtil {

    private final UserSessionLookupService lookup;

    public IdentityUtilImpl(UserSessionLookupService lookup) {
        this.lookup = lookup;
    }

    @Override
    public Optional<SessionLite> findSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return Optional.empty();
        SessionPrincipal p = lookup.findPrincipal(sessionId);
        if (p == null) return Optional.empty();
        return Optional.of(new SessionLite(
                p.sessionId(),
                p.userId(),
                p.roleId(),
                p.roleName(),
                p.names(),
                p.phoneNumber(),
                p.active(),
                p.firebaseToken()
        ));
    }
}
