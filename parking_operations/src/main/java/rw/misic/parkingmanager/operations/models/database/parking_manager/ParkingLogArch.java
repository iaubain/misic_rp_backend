package rw.misic.parkingmanager.operations.models.database.parking_manager;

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
import rw.misic.parkingmanager.operations.models.common.ParkingStatus;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Append-only archive of closed parking logs. Column shape mirrors {@link ParkingLog}
 * but FKs are dropped (point-in-time snapshot only); keep ids as scalars.
 */
@Entity
@Table(
        name = "parking_logs_arch",
        indexes = {
                @Index(name = "ix_parking_logs_arch_plate", columnList = "vehicle_number_plate"),
                @Index(name = "ix_parking_logs_arch_status", columnList = "status")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class ParkingLogArch extends BaseEntity {

    @Column(name = "vehicle_number_plate", nullable = false, length = 32)
    private String vehicleNumberPlate;

    @Column(name = "vehicle_type", length = 120)
    private String vehicleType;

    @Column(name = "vehicle_tariff_id", length = 120)
    private String vehicleTariffId;

    @Column(name = "park_in_session_id", length = 120)
    private String parkInSessionId;

    @Column(name = "park_in_time")
    private Date parkInTime;

    @Column(name = "park_out_session_id", length = 120)
    private String parkOutSessionId;

    @Column(name = "park_out_time")
    private Date parkOutTime;

    @Column(name = "park_unit_spent")
    private Integer parkUnitSpent;

    @Column(name = "parking_charges", precision = 18, scale = 2)
    private BigDecimal parkingCharges;

    @Column(name = "parking_charge_id", length = 120)
    private String parkingChargeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ParkingStatus status;

    @Column(name = "park_in_location_id")
    private Integer parkInLocationId;

    @Column(name = "park_out_location_id")
    private Integer parkOutLocationId;

    @Column(name = "existing_balance", precision = 18, scale = 2)
    private BigDecimal existingBalance;

    @Column(name = "billing_recorded")
    private Boolean billingRecorded;

    @Column(name = "billing_upstream_ref", length = 120)
    private String billingUpstreamRef;

    @Column(name = "billing_last_error", length = 1000)
    private String billingLastError;

    /** Snapshot of ParkingLog.actions — audit trail for cross-lifecycle operations. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "actions")
    private JsonNode actions;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "subscription")
    private JsonNode subscription;

    @Column(name = "subscription_fetched_at")
    private Date subscriptionFetchedAt;
}
