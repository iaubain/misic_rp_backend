package rw.misic.parkingmanager.identity.service.auth;

import rw.misic.parkingmanager.identity.models.common.ValidateResponse;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

/**
 * Pluggable per-scheme validator. Implementations are picked up as Spring beans
 * and dispatched by {@code AuthenticationServiceImpl} based on the {@code type}
 * query parameter. Add a new scheme (Digest, DPoP, …) by implementing this
 * interface — the dispatcher wires it automatically.
 */
public interface TokenValidator {

    /** Scheme name as it appears in the {@code Authorization} header, e.g. {@code Bearer}. */
    String supportedType();

    /**
     * Validate the token. Implementations throw {@link ApplicationException}
     * (unauthorized / bad-request) on failure; a returned response means the
     * credentials/token are accepted.
     *
     * @param authorizationHeader the full header value ("Bearer eyJ…" or "Basic …")
     * @param deviceId            the deviceId query param — may be null for schemes that don't need it
     */
    ValidateResponse validate(RequestBaseData ctx, String authorizationHeader, String deviceId);

    /** Strips {@code "<supportedType> "} from the header; raises standard 401s on malformed input. */
    default String trimScheme(String authorizationHeader) {
        if (authorizationHeader == null || authorizationHeader.isBlank()) {
            throw ApplicationException.unauthorized("AUTHORIZATION_HEADER_MISSING",
                    "Authorization header is required");
        }
        String trimmed = authorizationHeader.trim();
        String prefix = supportedType() + " ";
        if (!trimmed.regionMatches(true, 0, prefix, 0, prefix.length())) {
            throw ApplicationException.unauthorized("AUTHORIZATION_SCHEME_UNSUPPORTED",
                    "Authorization header does not start with '" + supportedType() + " '");
        }
        String token = trimmed.substring(prefix.length()).trim();
        if (token.isEmpty()) {
            throw ApplicationException.unauthorized("TOKEN_MISSING",
                    "token portion of Authorization is empty");
        }
        return token;
    }
}
