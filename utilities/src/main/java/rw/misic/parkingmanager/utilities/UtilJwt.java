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
     * One-way, deterministic pseudonymisation of a user id for use as the JWT {@code sub} claim.
     * Same {@code userId} always maps to the same hash (per server key), but the raw id can't
     * be recovered without the key. The {@code u_} prefix keeps the shape human-recognisable
     * as "a user pseudonym" and reserves room to swap the derivation scheme later.
     *
     * <p>Server-side authz still works because the session lookup goes through {@code sid}, not
     * {@code sub}; {@code sub} is now opaque to peers.
     */
    public static String digestUserId(String serverKey, String userId) {
        if (serverKey == null || serverKey.isBlank()) {
            throw new IllegalStateException("IDENTITY_AUTH_JWT_SERVER_KEY is not configured");
        }
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("userId is required");
        }
        // HMAC_SHA256 gives us 32 bytes; truncate to 16 → ~128-bit opaque id, ample collision room.
        byte[] full = hmacBytes("uid:" + userId, serverKey);
        byte[] truncated = new byte[16];
        System.arraycopy(full, 0, truncated, 0, 16);
        return "u_" + B64URL.encodeToString(truncated);
    }

    /**
     * Derives a per-session HS256 secret:
     * {@code HMAC_SHA256(serverKey, deviceId + ":" + sessionId + ":" + salt)}.
     *
     * <p>The three mixed inputs each serve a purpose:
     * <ul>
     *   <li>{@code deviceId} — binds the token to the physical device it was minted on;
     *       stealing the token alone (without the device) can't forge a new one.</li>
     *   <li>{@code sessionId} — separates concurrent sessions on the same device.</li>
     *   <li>{@code salt} — random per authenticate, gives rotation value beyond the
     *       deterministic deviceId/sessionId inputs. Pass {@code null} or empty to keep the
     *       old 2-input behaviour (for validating tokens issued before this field existed).</li>
     * </ul>
     */
    public static String deriveSessionSecret(String serverKey, String deviceId, String sessionId, String salt) {
        if (serverKey == null || serverKey.isBlank()) {
            throw new IllegalStateException("IDENTITY_AUTH_JWT_SERVER_KEY is not configured");
        }
        if (deviceId == null || deviceId.isBlank()) {
            throw ApplicationException.badRequest("DEVICE_ID_REQUIRED", "device.id is required to derive a session secret");
        }
        String message = deviceId + ":" + sessionId;
        if (salt != null && !salt.isBlank()) {
            message = message + ":" + salt;
        }
        return hmacSha256(message, serverKey);
    }

    /** Back-compat overload — equivalent to passing {@code salt = null}. */
    public static String deriveSessionSecret(String serverKey, String deviceId, String sessionId) {
        return deriveSessionSecret(serverKey, deviceId, sessionId, null);
    }

    /**
     * Extract a stable actor identifier from an {@code Authorization} header for audit columns
     * ({@code created_by} / {@code updated_by}). Prefers {@code profile.phoneNumber} when
     * present (readable for ops), otherwise falls back to the {@code sid} claim; returns
     * {@code "system"} when no token is on the header or parsing fails.
     *
     * <p>Signature is <b>not verified</b> here — audit columns are informational, not an authz
     * surface. The actual authz check happens at the {@code @RequiresValidToken} interceptor.
     */
    public static String auditSubject(String authorizationHeader) {
        String token = extractBearerToken(authorizationHeader);
        if (token == null) return "system";
        try {
            Object profile = readClaim(token, "profile");
            if (profile instanceof Map<?, ?> map) {
                Object phone = map.get("phoneNumber");
                if (phone != null && !String.valueOf(phone).isBlank()) {
                    return String.valueOf(phone);
                }
            }
            String sid = readSessionId(token);
            return sid == null || sid.isBlank() ? "system" : sid;
        } catch (Exception ex) {
            return "system";
        }
    }

    /** {@code "Bearer xyz"} → {@code "xyz"}; raw tokens are returned as-is. Null / blank → null. */
    private static String extractBearerToken(String header) {
        if (header == null || header.isBlank()) return null;
        String trimmed = header.trim();
        if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
            String tail = trimmed.substring(7).trim();
            return tail.isEmpty() ? null : tail;
        }
        return trimmed;
    }

    /** 32 bytes of CSPRNG output, base64url-encoded without padding. */
    public static String newSessionSalt() {
        byte[] b = new byte[32];
        new java.security.SecureRandom().nextBytes(b);
        return B64URL.encodeToString(b);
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
        return B64URL.encodeToString(hmacBytes(message, key));
    }

    private static byte[] hmacBytes(String message, String key) {
        try {
            Mac mac = Mac.getInstance(HS256);
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), HS256));
            return mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }
}
