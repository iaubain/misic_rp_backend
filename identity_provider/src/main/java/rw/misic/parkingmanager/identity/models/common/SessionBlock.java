package rw.misic.parkingmanager.identity.models.common;

/**
 * Session info returned to the caller. {@code type} is the auth scheme the
 * client should send back on every call ({@code Authorization: <type> <accessToken>}).
 * Today that's always {@code Bearer}; configurable via {@code IDENTITY_AUTH_TOKEN_TYPE}.
 */
public record SessionBlock(
        String sessionId,
        String type,
        String accessToken,
        String refreshToken,
        int expiresInSec
) {
}
