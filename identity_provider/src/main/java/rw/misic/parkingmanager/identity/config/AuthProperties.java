package rw.misic.parkingmanager.identity.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Identity policy. Token TTLs are expressed in minutes (env-friendly units);
 * the service multiplies by 60 when the response needs seconds.
 */
@Component
@ConfigurationProperties(prefix = "identity.auth")
@Getter
@Setter
public class AuthProperties {

    /** Role IDs allowed to authenticate; others are rejected before a session is created. */
    private List<Integer> allowedRoleIds = List.of();
    private int accessTokenTtlMinutes = 30;
    private int refreshTokenTtlMinutes = 43_200; // 30 days

    /**
     * Server-side secret mixed with the device id to derive a per-session HS256 key.
     * MUST be overridden in production via {@code IDENTITY_JWT_SERVER_KEY} — the default
     * is a placeholder suitable only for local development.
     */
    private String jwtServerKey = "dev-only-change-me";

    /**
     * Auth scheme announced in the login response and expected in the
     * {@code Authorization} header on every subsequent call. Default {@code Bearer};
     * override via {@code IDENTITY_AUTH_TOKEN_TYPE} if the client speaks a different scheme.
     */
    private String tokenType = "Bearer";
}
