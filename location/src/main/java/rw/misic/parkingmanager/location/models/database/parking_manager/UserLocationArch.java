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

import java.util.Date;

/**
 * Cold-storage mirror of {@link UserLocation}. The archive scheduler moves every
 * row beyond the N most recent per device here, keeping the live table small
 * for frequent "last known position" lookups.
 *
 * <p>Same column shape plus {@code archivedAt}; id is preserved so any trailing
 * reference to the original row can still find it via a UNION read.
 */
@Entity
@Table(
        name = "user_locations_arch",
        indexes = {
                @Index(name = "ix_user_locations_arch_device_serial", columnList = "device_serial_number"),
                @Index(name = "ix_user_locations_arch_archived_at", columnList = "archived_at"),
                @Index(name = "ix_user_locations_arch_device_archived", columnList = "device_serial_number, archived_at")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class UserLocationArch extends BaseEntity {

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

    @Column(name = "captured_at")
    private Date capturedAt;

    @Column(name = "archived_at", nullable = false)
    private Date archivedAt;
}
