package rw.misic.parkingmanager.tariff.models.database.parking_manager;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

@Entity
@Table(
        name = "vehicle_types",
        uniqueConstraints = @UniqueConstraint(name = "uk_vehicle_types_name", columnNames = "name")
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class VehicleType extends BaseEntity {

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "alias", length = 120)
    private String alias;

    @Column(name = "description", length = 500)
    private String description;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "config")
    private JsonNode config;
}
