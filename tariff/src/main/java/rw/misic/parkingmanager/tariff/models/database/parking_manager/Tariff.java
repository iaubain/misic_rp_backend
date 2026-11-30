package rw.misic.parkingmanager.tariff.models.database.parking_manager;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;
import tools.jackson.databind.JsonNode;

@Entity
@Table(name = "tariffs")
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class Tariff extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "vehicle_type_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_tariffs_vehicle_type")
    )
    private VehicleType vehicleType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "tariff_config", nullable = false)
    private JsonNode tariffConfig;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "charge_cap_config")
    private JsonNode chargeCapConfig;
}
