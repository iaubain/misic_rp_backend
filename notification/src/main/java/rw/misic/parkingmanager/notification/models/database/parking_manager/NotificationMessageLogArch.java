package rw.misic.parkingmanager.notification.models.database.parking_manager;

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
 * Terminal-state message rows get moved here by the nightly archive scheduler.
 * Same shape as {@link NotificationMessageLog} + an {@code archivedAt} stamp.
 * Keeps the live table tight so retry sweeps stay cheap.
 */
@Entity
@Table(
        name = "notification_messages_arch",
        indexes = {
                @Index(name = "ix_notification_messages_arch_user_id", columnList = "user_id"),
                @Index(name = "ix_notification_messages_arch_template_name", columnList = "template_name"),
                @Index(name = "ix_notification_messages_arch_archived_at", columnList = "archived_at")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class NotificationMessageLogArch extends BaseEntity {

    @Column(name = "template_name", nullable = false, length = 120)
    private String templateName;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 32)
    private NotificationKind kind;

    @Column(name = "destination", nullable = false, length = 1000)
    private String destination;

    @Column(name = "user_id", length = 120)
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

    @Column(name = "delivered_by", length = 120)
    private String deliveredBy;

    @Column(name = "archived_at", nullable = false)
    private Date archivedAt;
}
