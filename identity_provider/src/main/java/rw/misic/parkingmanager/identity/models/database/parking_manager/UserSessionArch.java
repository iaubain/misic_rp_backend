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

/**
 * Cold-storage mirror of {@link UserSession}. Killed / inactive / long-expired sessions
 * get moved here by {@code UserSessionArchiveScheduler} so the live {@code user_sessions}
 * table stays tight — which matters for every bearer-token validation (each hit does a
 * lookup by sid on the live table).
 *
 * <p>Same column shape as {@code UserSession} plus {@code archivedAt} and {@code archiveReason}
 * so we can distinguish "operator-killed" from "naturally expired" when auditing.
 * The row's id is preserved so any lingering FK (e.g. {@code parking_logs.park_in_session_id})
 * still resolves after a UNION-style read.
 */
@Entity
@Table(
        name = "user_sessions_arch",
        indexes = {
                @Index(name = "ix_user_sessions_arch_user_id", columnList = "user_id"),
                @Index(name = "ix_user_sessions_arch_username", columnList = "username"),
                @Index(name = "ix_user_sessions_arch_archived_at", columnList = "archived_at"),
                @Index(name = "ix_user_sessions_arch_reason", columnList = "archive_reason")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class UserSessionArch extends BaseEntity {

    @Column(name = "user_id", nullable = false, length = 120)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String userId;

    @Column(name = "username", length = 150)
    private String username;

    @Column(name = "session_secret", length = 255)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String sessionSecret;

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

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "session_tokens")
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private JsonNode sessionTokens;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "device")
    private JsonNode device;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(name = "firebase_token", length = 500)
    private String firebaseToken;

    @Column(name = "archived_at", nullable = false)
    private Date archivedAt;

    /** Why the row was archived — "KILLED" (active=false), "EXPIRED" (session long past). */
    @Column(name = "archive_reason", nullable = false, length = 24)
    private String archiveReason;
}
