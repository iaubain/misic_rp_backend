package rw.misic.parkingmanager.operations.models.database.parking_manager;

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

import java.util.Date;

/**
 * Transient / volatile cache of a vehicle's owner contact info. One row per plate; the
 * payload is the raw JSON array returned by {@code misic-get-vehicle-contact}, so callers
 * can read the first address without re-parsing the upstream response.
 *
 * <p>Refreshed on every park-in / park-out — but only when the upstream call returns a
 * non-empty array. An empty response is treated as "no update"; the previous row stays
 * intact so operators always have the most recent known-good contact.
 *
 * <p>No CRUD API: this is an in-app operational cache, not a managed domain object.
 *
 * <p>Shape of {@link #addresses}:
 * <pre>
 *   [
 *     {"address":"250785534672","addressType":"msisdn","contactName":"ISHIMWE","lang":"rw","numberPlate":"RAA071W"}
 *   ]
 * </pre>
 */
@Entity
@Table(
        name = "vehicle_owner_contacts",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_vehicle_owner_contacts_plate",
                columnNames = "vehicle_number_plate"),
        indexes = @Index(name = "ix_vehicle_owner_contacts_fetched", columnList = "last_fetched_at")
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class VehicleOwnerContact extends BaseEntity {

    @Column(name = "vehicle_number_plate", nullable = false, length = 32)
    private String vehicleNumberPlate;

    /** Raw upstream array; never overwritten with an empty value. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "addresses", nullable = false)
    private JsonNode addresses;

    @Column(name = "last_fetched_at")
    private Date lastFetchedAt;
}
