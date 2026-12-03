package rw.misic.parkingmanager.operations.models.database.parking_manager;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import rw.misic.parkingmanager.operations.models.common.VehicleTypeProvenance;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;

/**
 * Singleton runtime config for the parking module. One row, named {@value #SINGLETON_NAME},
 * created and kept in place by {@code ParkingDefaultsSeeder}. Operators edit the fields in
 * place to flip behaviour without restarts.
 */
@Entity
@Table(
        name = "parking_defaults",
        uniqueConstraints = @UniqueConstraint(name = "uk_parking_defaults_name", columnNames = "name")
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class ParkingDefaults extends BaseEntity {

    public static final String SINGLETON_NAME = "DEFAULTS";

    @Column(name = "name", nullable = false, length = 32)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "vehicle_type_provenance", nullable = false, length = 32)
    private VehicleTypeProvenance vehicleTypeProvenance = VehicleTypeProvenance.UI_PROVIDED;

    /** Name of the {@code VehicleType} to use when the park-in request omits one. */
    @Column(name = "default_vehicle_type_name", nullable = false, length = 120)
    private String defaultVehicleTypeName = "class_1";
}
