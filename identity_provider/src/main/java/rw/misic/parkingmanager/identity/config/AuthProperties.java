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
     * MUST be overridden in production via {@code IDENTITY_AUTH_JWT_SERVER_KEY}
     * (prefix is {@code identity.auth}; Spring relaxed binding converts
     *  {@code identity.auth.jwt-server-key} ↔ {@code IDENTITY_AUTH_JWT_SERVER_KEY}).
     * The default is a placeholder suitable only for local development.
     */
    private String jwtServerKey = "dev-only-change-me";

    /**
     * Auth scheme announced in the login response and expected in the
     * {@code Authorization} header on every subsequent call. Default {@code Bearer};
     * override via {@code IDENTITY_AUTH_TOKEN_TYPE} if the client speaks a different scheme.
     */
    private String tokenType = "Bearer";

    private Archive       archive       = new Archive();
    private LocationProbe locationProbe = new LocationProbe();

    @Getter @Setter
    public static class LocationProbe {
        /** How often the probe sweep runs. Default every 2 hours. */
        private String cron = "0 0 */2 * * *";
        /** Page size for the paginated active-session scan. */
        private int pageSize = 100;
    }

    @Getter @Setter
    public static class Archive {
        /** Cron for the nightly session-archive sweep. Default 02:15 to stagger from
         *  the notification archive (02:00). */
        private String cron = "0 15 2 * * *";

        /**
         * Grace horizon. A killed (active=false) or expired session is only moved to
         * {@code user_sessions_arch} once {@code max(sessionEnds, updatedDate, sessionStarts)}
         * is older than this many minutes. Default 1 day — gives 24h for any trailing
         * callback / inspection work to reference the session before we pull the row.
         */
        private int olderThanMinutes = 1440;

        /**
         * Also sweep sessions that are still active=true but can never be used again —
         * their {@code sessionStarts} is older than the refresh-token TTL plus this many
         * minutes of slack. Set to zero (default) to compute slack = {@code olderThanMinutes}.
         */
        private int expiredSlackMinutes = 0;

        /** Max rows moved per tick. */
        private int batchSize = 500;
    }
}
