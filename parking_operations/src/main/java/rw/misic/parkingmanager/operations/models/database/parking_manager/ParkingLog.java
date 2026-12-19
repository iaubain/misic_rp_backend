package rw.misic.parkingmanager.operations.models.database.parking_manager;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.operations.models.common.ParkingStatus;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.Tariff;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.Date;

@Entity
@Table(
        name = "parking_logs",
        indexes = {
                @Index(name = "ix_parking_logs_plate", columnList = "vehicle_number_plate"),
                @Index(name = "ix_parking_logs_status", columnList = "status"),
                @Index(name = "ix_parking_logs_next_inspection", columnList = "next_inspection_due"),
                @Index(name = "ix_parking_logs_plate_status", columnList = "vehicle_number_plate, status")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class ParkingLog extends BaseEntity {

    @Column(name = "vehicle_number_plate", nullable = false, length = 32)
    private String vehicleNumberPlate;

    @Column(name = "vehicle_type", length = 120)
    private String vehicleType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vehicle_tariff_id",
            foreignKey = @ForeignKey(name = "fk_parking_logs_tariff"))
    private Tariff vehicleTariffType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "park_in_session_id",
            foreignKey = @ForeignKey(name = "fk_parking_logs_park_in_session"))
    private UserSession parkInSession;

    @Column(name = "park_in_time")
    private Date parkInTime;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "park_out_session_id",
            foreignKey = @ForeignKey(name = "fk_parking_logs_park_out_session"))
    private UserSession parkOutSession;

    @Column(name = "park_out_time")
    private Date parkOutTime;

    @Column(name = "park_unit_spent")
    private Integer parkUnitSpent;

    @Column(name = "parking_charges", precision = 18, scale = 2)
    private BigDecimal parkingCharges;

    @Column(name = "parking_charge_id", length = 120)
    private String parkingChargeId;

    @Column(name = "next_inspection_due")
    private Date nextInspectionDue;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ParkingStatus status;

    /**
     * Snapshot of the park-in conductor's deployment zone id (from {@code session.deployment.zone.id}).
     * Captures where the vehicle was parked even if the session's deployment changes later —
     * cross-zone reports and billing reconciliation depend on this staying put.
     */
    @Column(name = "park_in_location_id")
    private Integer parkInLocationId;

    /**
     * Snapshot of the park-out conductor's deployment zone id. May differ from
     * {@link #parkInLocationId} when a different conductor closes the log.
     */
    @Column(name = "park_out_location_id")
    private Integer parkOutLocationId;

    /**
     * Outstanding parking debt fetched from the upstream accounts service after park-in.
     * Default 0 until the async {@code misic-get-vehicle-debt} call lands. Negative values
     * from upstream (e.g. {@code -1320.0}) are stored as a positive owed amount.
     */
    @Column(name = "existing_balance", nullable = false, precision = 18, scale = 2)
    private BigDecimal existingBalance = BigDecimal.ZERO;

    @Column(name = "balance_fetched_at")
    private Date balanceFetchedAt;

    /** True once {@code misic-record-parking-billing} has confirmed (code 100 or duplicate 101). */
    @Column(name = "billing_recorded", nullable = false)
    private boolean billingRecorded = false;

    @Column(name = "billing_recorded_at")
    private Date billingRecordedAt;

    /** Upstream classification code — {@code 100} / {@code 101} on success, error code otherwise. */
    @Column(name = "billing_upstream_ref", length = 120)
    private String billingUpstreamRef;

    @Column(name = "billing_last_error", length = 1000)
    private String billingLastError;

    @Column(name = "billing_retry_count", nullable = false)
    private int billingRetryCount = 0;

    /**
     * Free-form audit trail for operations that mutate this row across its lifecycle —
     * reopenings, merges, overrides, anything that benefits from leaving a crumb for ops to
     * trace later. Shape: {@code [{"actionName": "...", "correlationId": "...", "message": "..."}]}.
     * Starts {@code null}; appenders should initialize to an empty array before pushing.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "actions")
    private JsonNode actions;

    /**
     * Raw response body of the upstream {@code misic-subscription-inquiry} call fired on
     * park-in. Shape:
     * <pre>{@code { plateNum, status, subscriptionId, creationTime, expirationTime, locationId } }</pre>
     * Null until the async call lands (or if it failed / returned no active subscription).
     * {@link #hasActiveSubscription()} evaluates "active right now" from this blob; we deliberately
     * do not persist a cached boolean — subscription validity is time-sensitive and would go stale.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "subscription")
    private JsonNode subscription;

    @Column(name = "subscription_fetched_at")
    private Date subscriptionFetchedAt;

    /**
     * True only when the stored subscription blob matches this vehicle's plate, status is ACTIVE,
     * and {@code expirationTime} hasn't passed yet. Re-evaluated on every call so an expired
     * subscription naturally becomes non-active without a re-fetch.
     */
    @Transient
    @JsonProperty(value = "hasActiveSubscription", access = JsonProperty.Access.READ_ONLY)
    public boolean hasActiveSubscription() {
        if (subscription == null || subscription.isNull()) return false;
        String plate = textOrNull(subscription, "plateNum");
        String status = textOrNull(subscription, "status");
        String exp = textOrNull(subscription, "expirationTime");
        if (plate == null || vehicleNumberPlate == null) return false;
        if (!vehicleNumberPlate.equalsIgnoreCase(plate)) return false;
        if (!"ACTIVE".equalsIgnoreCase(status)) return false;
        if (exp == null) return false;
        try {
            return !java.time.Instant.parse(exp).isBefore(java.time.Instant.now());
        } catch (java.time.format.DateTimeParseException ex) {
            return false;
        }
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return null;
        String v = node.get(field).asString();
        return v == null || v.isBlank() ? null : v;
    }

    /**
     * How much the vehicle owes right now, combining the current stay with any pre-existing
     * balance on its account. Lives on the response only (never persisted); recomputed from
     * {@link #existingBalance} and {@link #parkingCharges} on each serialisation.
     *
     * <p>{@code existingBalance} is signed per upstream convention:
     * <ul>
     *   <li>Negative → the vehicle owes that amount. {@code payableAmount = charges + |balance|}.</li>
     *   <li>Positive → the vehicle has credit / savings. {@code payableAmount = max(0, charges - balance)}.</li>
     *   <li>Null / zero → {@code payableAmount = charges}.</li>
     * </ul>
     * Both nulls are treated as zero so the field is always a non-negative {@code BigDecimal}.
     */
    @Transient
    @JsonProperty(value = "payableAmount", access = JsonProperty.Access.READ_ONLY)
    public BigDecimal getPayableAmount() {
        // Active subscription short-circuits — the vehicle has already paid upstream for this
        // window so neither the stay nor any pre-existing balance is on the hook here.
        if (hasActiveSubscription()) return BigDecimal.ZERO;

        BigDecimal bal = existingBalance == null ? BigDecimal.ZERO : existingBalance;
        BigDecimal charges = parkingCharges == null ? BigDecimal.ZERO : parkingCharges;
        BigDecimal payable = charges.subtract(bal);  // works for both signs of bal
        return payable.signum() < 0 ? BigDecimal.ZERO : payable;
    }
}
