package rw.misic.parkingmanager.operations.models.database.parking_manager;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import rw.misic.parkingmanager.operations.models.common.InspectionKind;
import rw.misic.parkingmanager.operations.models.common.InspectionStatus;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;

import java.util.Date;

@Entity
@Table(name = "parking_inspection_calls_arch")
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class ParkingInspectionCallArch extends BaseEntity {

    @Column(name = "parking_log_id", nullable = false, length = 120)
    private String parkingLogId;

    @Column(name = "vehicle_number_plate", nullable = false, length = 32)
    private String vehicleNumberPlate;

    @Column(name = "inspection_due", nullable = false)
    private Date inspectionDue;

    @Enumerated(EnumType.STRING)
    @Column(name = "inspection_status", nullable = false, length = 32)
    private InspectionStatus inspectionStatus;

    @Column(name = "inspection_message", length = 500)
    private String inspectionMessage;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 32)
    private InspectionKind kind;

    @Column(name = "pending_parking_log_id", length = 120)
    private String pendingParkingLogId;
}
