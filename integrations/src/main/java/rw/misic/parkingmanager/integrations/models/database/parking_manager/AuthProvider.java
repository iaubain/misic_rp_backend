package rw.misic.parkingmanager.integrations.models.database.parking_manager;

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
import rw.misic.parkingmanager.integrations.models.common.AuthProviderKind;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;
import tools.jackson.databind.JsonNode;

/**
 * Upstream auth provider. Referenced by {@code IntegrationTemplate.authProviderName} —
 * nullable on the template side (templates without auth just skip this step).
 */
@Entity
@Table(
        name = "auth_providers",
        uniqueConstraints = @UniqueConstraint(name = "uk_auth_providers_name", columnNames = "name"),
        indexes = @Index(name = "ix_auth_providers_kind_enabled", columnList = "kind, enabled")
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class AuthProvider extends BaseEntity {

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 32)
    private AuthProviderKind kind;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "configuration")
    private JsonNode configuration;
}
