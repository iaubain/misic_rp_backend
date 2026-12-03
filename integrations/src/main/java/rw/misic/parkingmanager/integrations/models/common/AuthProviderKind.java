package rw.misic.parkingmanager.integrations.models.common;

/**
 * How the integration pipeline authenticates upstream:
 * <ul>
 *   <li>{@code BASIC} — RFC 7617. Config: {username, password} (or {header} for a pre-encoded value).
 *       The {@code Authorization: Basic …} header is injected on every request. Fully implemented.</li>
 *   <li>{@code USERNAME_PASSWORD} — exchange username/password for an access token at a token endpoint,
 *       cache it, re-authenticate on expiry. Config: {tokenEndpoint, username, password, tokenPath,
 *       expiresInPath, tokenType}. Wired here as the interface + enum entry; executor logs and skips
 *       the auth header until the implementer is lit up.</li>
 * </ul>
 */
public enum AuthProviderKind {
    BASIC,
    USERNAME_PASSWORD
}
