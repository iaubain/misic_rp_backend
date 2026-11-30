package rw.misic.parkingmanager.utilities;

import rw.misic.parkingmanager.utilities.exception.ApplicationException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Minimal HS256 JWT helper — hand-rolled on top of {@code javax.crypto.Mac},
 * no external JWT library pulled in. Intentionally small surface:
 * generate / readClaimsUnverified / requireNotExpired / readSessionId /
 * verify / deriveSessionSecret.
 *
 * The HS256 secret is per-session and derived from the device id so a stolen
 * token cannot be verified anywhere else — swapping devices means a new secret
 * (and a forced re-login because session binding breaks).
 */
public final class UtilJwt {

    private static final String HS256 = "HmacSHA256";
    private static final Base64.Encoder B64URL = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64URLD = Base64.getUrlDecoder();

    public record Claims(String sid, String sub, long iat, long exp) {
    }

    private UtilJwt() {
    }

    /** Generates a signed HS256 JWT with only the core claims. */
    public static String generate(String sessionId, String subject, String secret, long ttlSeconds) {
        return generate(sessionId, subject, secret, ttlSeconds, Map.of());
    }

    /**
     * Generates a signed HS256 JWT. Core claims ({@code sid, sub, iat, exp}) are always set;
     * {@code extraClaims} are merged on top so callers can embed profile / role / deployment / supervisor.
     */
    public static String generate(String sessionId, String subject, String secret, long ttlSeconds,
                                  Map<String, Object> extraClaims) {
        long now = System.currentTimeMillis() / 1000;
        long exp = now + ttlSeconds;

        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "HS256");
        header.put("typ", "JWT");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sid", sessionId);
        payload.put("sub", subject);
        payload.put("iat", now);
        payload.put("exp", exp);
        if (extraClaims != null) {
            extraClaims.forEach((k, v) -> {
                if (v != null) payload.put(k, v);
            });
        }

        String h = base64UrlEncode(UtilSerializer.toJsonString(header));
        String p = base64UrlEncode(UtilSerializer.toJsonString(payload));
        String signInput = h + "." + p;
        String sig = hmacSha256(signInput, secret);
        return signInput + "." + sig;
    }

    /** Parses the payload without verifying the signature. Use with caution. */
    public static Claims readClaimsUnverified(String token) {
        String[] parts = split(token);
        String payloadJson = new String(B64URLD.decode(parts[1]), StandardCharsets.UTF_8);
        Claims c = UtilSerializer.fromJsonString(payloadJson, Claims.class);
        if (c == null || c.sid() == null || c.sub() == null) {
            throw ApplicationException.unauthorized("TOKEN_MALFORMED", "missing required JWT claims");
        }
        return c;
    }

    /** Reads just the session id ({@code sid} claim) without signature verification. */
    public static String readSessionId(String token) {
        return readClaimsUnverified(token).sid();
    }

    /**
     * Extract an arbitrary claim from the token payload without verifying the signature.
     * Returns {@code null} when the claim is missing. Useful for picking up embedded
     * {@code role}, {@code profile}, {@code deployment} trees without binding to a record.
     */
    public static Object readClaim(String token, String claimName) {
        if (claimName == null || claimName.isBlank()) {
            throw new IllegalArgumentException("claimName is required");
        }
        String[] parts = split(token);
        String payloadJson = new String(B64URLD.decode(parts[1]), StandardCharsets.UTF_8);
        @SuppressWarnings("unchecked")
        Map<String, Object> claims = UtilSerializer.fromJsonString(payloadJson, Map.class);
        if (claims == null) return null;
        return claims.get(claimName);
    }

    /**
     * Reads the expiration (no signature check) and throws
     * {@code UNAUTHORIZED / TOKEN_EXPIRED} when past {@code exp}.
     */
    public static void requireNotExpired(String token) {
        Claims c = readClaimsUnverified(token);
        long now = System.currentTimeMillis() / 1000;
        if (c.exp() < now) {
            throw ApplicationException.unauthorized("TOKEN_EXPIRED", "access token expired");
        }
    }

    /** HS256 signature verification. Constant-time compare. */
    public static boolean verify(String token, String secret) {
        String[] parts = split(token);
        String signInput = parts[0] + "." + parts[1];
        String expected = hmacSha256(signInput, secret);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                parts[2].getBytes(StandardCharsets.UTF_8)
        );
    }

    /**
     * Derives a per-session HS256 secret: {@code HMAC_SHA256(serverKey, deviceId + ":" + sessionId)}.
     * The sessionId salt means two sessions on the same device get different secrets.
     */
    public static String deriveSessionSecret(String serverKey, String deviceId, String sessionId) {
        if (serverKey == null || serverKey.isBlank()) {
            throw new IllegalStateException("IDENTITY_JWT_SERVER_KEY is not configured");
        }
        if (deviceId == null || deviceId.isBlank()) {
            throw ApplicationException.badRequest("DEVICE_ID_REQUIRED", "device.id is required to derive a session secret");
        }
        return hmacSha256(deviceId + ":" + sessionId, serverKey);
    }

    // --- internals ---

    private static String[] split(String token) {
        if (token == null || token.isBlank()) {
            throw ApplicationException.unauthorized("TOKEN_MALFORMED", "token is empty");
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw ApplicationException.unauthorized("TOKEN_MALFORMED", "expected 3 JWT parts, got " + parts.length);
        }
        return parts;
    }

    private static String base64UrlEncode(String s) {
        return B64URL.encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String hmacSha256(String message, String key) {
        try {
            Mac mac = Mac.getInstance(HS256);
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), HS256));
            byte[] sig = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
            return B64URL.encodeToString(sig);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }
}
