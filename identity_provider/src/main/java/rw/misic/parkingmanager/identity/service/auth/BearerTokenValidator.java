package rw.misic.parkingmanager.identity.service.auth;

import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.identity.config.AuthProperties;
import rw.misic.parkingmanager.identity.models.common.ValidateResponse;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.identity.service.common.UserSessionService;
import rw.misic.parkingmanager.utilities.UtilJwt;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;
import tools.jackson.databind.JsonNode;

/**
 * HS256 JWT bearer tokens — the main scheme for the mobile client. Order of checks:
 *   trim → expiration (no sig) → sid extraction → session.active + session.type match
 *   → re-derive secret from (serverKey, deviceId, sid) → signature verify.
 */
@Component
public class BearerTokenValidator implements TokenValidator {

    public static final String TYPE = "Bearer";

    private final UserSessionService sessionService;
    private final AuthProperties props;

    public BearerTokenValidator(UserSessionService sessionService, AuthProperties props) {
        this.sessionService = sessionService;
        this.props = props;
    }

    @Override
    public String supportedType() {
        return TYPE;
    }

    @Override
    public ValidateResponse validate(RequestBaseData ctx, String authorizationHeader, String deviceId) {
        if (deviceId == null || deviceId.isBlank()) {
            throw ApplicationException.badRequest("DEVICE_ID_REQUIRED",
                    "deviceId query parameter is required for " + TYPE);
        }
        String token = trimScheme(authorizationHeader);

        UtilJwt.requireNotExpired(token);

        String sessionId = UtilJwt.readSessionId(token);
        UserSession session = sessionService.getById(ctx, sessionId);
        if (!session.isActive()) {
            throw ApplicationException.unauthorized("SESSION_INACTIVE", "session is not active");
        }
        String storedType = extractTokenType(session);
        if (storedType == null || !TYPE.equalsIgnoreCase(storedType)) {
            throw ApplicationException.unauthorized("TOKEN_TYPE_MISMATCH",
                    "type '" + TYPE + "' does not match session's stored type '" + storedType + "'");
        }

        // Mix the session salt (if present) into the derivation so pre-salt sessions still
        // verify. New sessions always have a salt; old sessions issued before the field
        // existed pass null and fall through to the original 2-input derivation.
        String derivedSecret = UtilJwt.deriveSessionSecret(
                props.getJwtServerKey(), deviceId, sessionId, session.getSessionSalt());
        if (!UtilJwt.verify(token, derivedSecret)) {
            throw ApplicationException.unauthorized("TOKEN_SIGNATURE_INVALID",
                    "signature did not match the secret derived from deviceId");
        }

        UtilJwt.Claims claims = UtilJwt.readClaimsUnverified(token);
        long remaining = claims.exp() - System.currentTimeMillis() / 1000;
        return new ValidateResponse(true, sessionId, claims.exp(), remaining);
    }

    private static String extractTokenType(UserSession session) {
        if (session.getSessionTokens() == null) return null;
        JsonNode n = session.getSessionTokens().get("type");
        return n == null || n.isNull() ? null : n.asText();
    }
}
