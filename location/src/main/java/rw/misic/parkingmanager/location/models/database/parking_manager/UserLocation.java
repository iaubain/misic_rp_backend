package rw.misic.parkingmanager.location.models.database.parking_manager;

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

/**
 * A single GPS fix recorded from a signed-in user's device. The archive scheduler
 * drains everything older than the Nth most recent per device into
 * {@link UserLocationArch}, so the live table stays small for cheap "where is
 * device X right now" queries.
 *
 * <p>Keyed by {@code deviceSerialNumber} (the {@code X-Device-Id} header the
 * mobile sends on every protected call) rather than username — one physical
 * tablet = one serial regardless of who signs in on it, which is what field
 * ops want to track.
 *
 * <p>{@code location} is a free-form JSON blob — expected shape
 * {@code {"longitude":..,"latitude":..,"speed":..,"other":{...}}} but the server
 * doesn't enforce it, giving the mobile room to add fields without a schema
 * change (bearing, accuracy, altitude, etc.) under {@code other}.
 */
@Entity
@Table(
        name = "user_locations",
        indexes = {
                @Index(name = "ix_user_locations_device_serial", columnList = "device_serial_number"),
                @Index(name = "ix_user_locations_session_id", columnList = "session_id"),
                @Index(name = "ix_user_locations_device_created", columnList = "device_serial_number, created_date")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class UserLocation extends BaseEntity {

    @Column(name = "device_serial_number", nullable = false, length = 150)
    private String deviceSerialNumber;

    @Column(name = "session_id", length = 120)
    private String sessionId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "device")
    private JsonNode device;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "location")
    private JsonNode location;

    /**
     * Mobile's own capture timestamp — distinct from {@code createdDate} (persist time).
     * Carried through batch uploads where the client buffers fixes offline and flushes later.
     * Nullable; when absent consumers should fall back to {@code createdDate}.
     */
    @Column(name = "captured_at")
    private java.util.Date capturedAt;
}
