package rw.misic.parkingmanager.notification.models.database.parking_manager;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import rw.misic.parkingmanager.notification.models.common.NotificationStatus;
import rw.misic.parkingmanager.notification_util.NotificationKind;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;
import tools.jackson.databind.JsonNode;

import java.util.Date;

/**
 * One row per (logical message, kind) — fan-out is materialised so retries + queries
 * are trivial. A templated message targeting {@code [FIREBASE, KAFKA]} produces two
 * rows; each has its own status, attempt count, and delivery timestamp.
 */
@Entity
@Table(
        name = "notification_messages",
        indexes = {
                @Index(name = "ix_notification_messages_status_created", columnList = "status, created_date"),
                @Index(name = "ix_notification_messages_template_name", columnList = "template_name"),
                @Index(name = "ix_notification_messages_user_id", columnList = "user_id")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class NotificationMessageLog extends BaseEntity {

    @Column(name = "template_name", nullable = false, length = 120)
    private String templateName;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 32)
    private NotificationKind kind;

    @Column(name = "destination", nullable = false, length = 1000)
    private String destination;

    @Column(name = "user_id", length = 120)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String userId;

    @Column(name = "subject", length = 500)
    private String subject;

    @Column(name = "body", length = 4000)
    private String body;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload")
    private JsonNode payload;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private NotificationStatus status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "last_attempt_at")
    private Date lastAttemptAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "delivered_at")
    private Date deliveredAt;

    /** Which provider actually accepted the message — audit for round-robin correctness. */
    @Column(name = "delivered_by", length = 120)
    private String deliveredBy;
}
