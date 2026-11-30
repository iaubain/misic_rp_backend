package rw.misic.parkingmanager.operations.models.database.parking_manager;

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
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.operations.models.common.ParkingStatus;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.Tariff;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;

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
}
