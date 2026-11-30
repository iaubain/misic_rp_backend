package rw.misic.parkingmanager.identity.models.common;

public record RefreshResponse(String type, String accessToken, String refreshToken, int expiresInSec) {
}
