package rw.misic.parkingmanager.identity.models.database.parking_manager;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;
import tools.jackson.databind.JsonNode;

import java.util.Date;

@Entity
@Table(
        name = "user_sessions",
        indexes = {
                @Index(name = "ix_user_sessions_user_id", columnList = "user_id"),
                @Index(name = "ix_user_sessions_username", columnList = "username"),
                @Index(name = "ix_user_sessions_is_active", columnList = "is_active")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class UserSession extends BaseEntity {

    @Column(name = "user_id", nullable = false, length = 120)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String userId;

    @Column(name = "username", length = 150)
    private String username;

    /**
     * Per-session HS256 signing secret, derived from device.id + sessionId + sessionSalt
     * at authentication time. Not exposed by the API; used by {@code UtilJwt.verify} when
     * validating access tokens.
     */
    @Column(name = "session_secret", length = 255)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String sessionSecret;

    /**
     * Per-session random salt mixed into the signing-secret derivation. Generated fresh on
     * every successful authenticate; never leaves the server (write-only on the API). Ensures
     * that two sessions that happen to share device.id + sessionId (unlikely but possible if
     * someone reuses ids) still get distinct signing secrets, and gives rotation value beyond
     * the deterministic HMAC of the fixed server key.
     */
    @Column(name = "session_salt", length = 64)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String sessionSalt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "deployment")
    private JsonNode deployment;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "profile")
    private JsonNode profile;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "role")
    private JsonNode role;

    @Column(name = "session_starts")
    private Date sessionStarts;

    @Column(name = "session_ends")
    private Date sessionEnds;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /**
     * JWT + refresh-token envelope. Write-only on the API surface — only the dedicated
     * {@code /authenticate} / {@code /refresh} controllers return the shape the mobile needs.
     * Entities that transitively reference a UserSession (parking logs, inspections, …)
     * must not leak access tokens through their default JSON serialization.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "session_tokens")
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private JsonNode sessionTokens;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "device")
    private JsonNode device;

    /**
     * FCM registration token used by the server to push notifications (inspection prompts,
     * async events). Lifted out of the {@code device} JSON on upsert so API responses can
     * safely echo the device block while keeping the token hidden ({@link JsonProperty.Access#WRITE_ONLY}).
     */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(name = "firebase_token", length = 500)
    private String firebaseToken;

    /**
     * The session's last-known location, carried as the raw LocationFix JSON
     * ({@code {longitude, latitude, capturedAt, other}}). Updated by the identity
     * module's lowest-priority {@code UserLocationRecordedListener} on every
     * {@code location.user.recorded} event. Null means "no fix on record" — the
     * probe scheduler treats that as "always stale, always probe".
     *
     * <p>Replaces the previous {@code location_update_timestamp} Date column — we
     * now carry the full fix so a deployment / team dashboard can render live
     * positions without an extra join to {@code user_locations}.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "last_known_location")
    private JsonNode lastKnownLocation;

    /**
     * Per-session location cadence profile. Null → server treats as the configured
     * default ({@code SHIFT_BACKGROUND}). Accepted values today:
     *   SHIFT_BACKGROUND (2-3 min, distance-gated), DISPATCH_ACTIVE (60s, no gating),
     *   SUSPENDED (mobile stops posting; the probe cycle wakes it via FCM).
     * Ops flips it with a direct UPDATE for now; admin endpoint TBD.
     */
    @Column(name = "location_profile", length = 32)
    private String locationProfile;
}
