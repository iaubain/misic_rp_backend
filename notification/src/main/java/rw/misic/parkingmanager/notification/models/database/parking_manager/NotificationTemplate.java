package rw.misic.parkingmanager.notification.models.database.parking_manager;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;
import tools.jackson.databind.JsonNode;

/**
 * Stored message template. {@code body} and {@code subject} may contain {@code ${key}}
 * placeholders — the listener substitutes them with the event's {@code templateValues}.
 *
 * <p>{@code kinds} is a JSON array of {@link rw.misic.parkingmanager.notification_util.NotificationKind}
 * values (serialized as strings). A template can fan out to more than one kind, e.g.
 * {@code ["FIREBASE","KAFKA"]} will materialise two {@code NotificationMessageLog} rows.
 */
@Entity
@Table(
        name = "notification_templates",
        uniqueConstraints = @UniqueConstraint(name = "uk_notification_templates_name", columnNames = "name"),
        indexes = @Index(name = "ix_notification_templates_enabled", columnList = "enabled")
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class NotificationTemplate extends BaseEntity {

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "subject", length = 500)
    private String subject;

    @Column(name = "body", length = 4000)
    private String body;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "kinds", nullable = false)
    private JsonNode kinds;

    /**
     * Kind-specific extras. Rendered with the same {@code ${key}} substitution pass as
     * subject + body, so placeholders inside {@code data} values resolve too. Shape is
     * free-form; conventional keys for FIREBASE are {@code priority}, {@code ttl},
     * {@code data}. The rendered metadata lands on {@code NotificationMessageLog.payload}.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata")
    private JsonNode metadata;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;
}
