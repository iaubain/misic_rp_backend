package rw.misic.parkingmanager.notification.models.database.parking_manager;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import rw.misic.parkingmanager.notification_util.NotificationKind;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;
import tools.jackson.databind.JsonNode;

/**
 * One row per provider configuration. Multiple rows of the same kind participate in
 * a per-kind round-robin pool. Flipping {@code enabled} is picked up by the loader
 * on its next refresh tick.
 */
@Entity
@Table(
        name = "notification_providers",
        uniqueConstraints = @UniqueConstraint(name = "uk_notification_providers_name", columnNames = "name"),
        indexes = {
                @Index(name = "ix_notification_providers_kind_enabled", columnList = "kind, enabled"),
                @Index(name = "ix_notification_providers_priority", columnList = "priority")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class NotificationProvider extends BaseEntity {

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 32)
    private NotificationKind kind;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    /** Lower number cycles earlier in the round-robin pool (ties broken by name). */
    @Column(name = "priority")
    private Integer priority;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "configuration")
    private JsonNode configuration;
}
