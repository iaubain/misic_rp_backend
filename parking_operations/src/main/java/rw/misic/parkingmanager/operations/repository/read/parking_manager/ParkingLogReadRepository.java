package rw.misic.parkingmanager.operations.repository.read.parking_manager;

import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.operations.models.common.ParkingStatus;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface ParkingLogReadRepository
        extends ReadOnlyRepository<ParkingLog, String>, FilterableRepository<ParkingLog> {

    Optional<ParkingLog> findFirstByVehicleNumberPlateAndStatusOrderByParkInTimeDesc(String plate, ParkingStatus status);

    /** Due for inspection: ONGOING logs whose next_inspection_due is in the past. Limited to {@code pageSize} rows. */
    @Query("""
            select pl from ParkingLog pl
            where pl.status = :status
              and pl.nextInspectionDue is not null
              and pl.nextInspectionDue <= :now
            order by pl.nextInspectionDue asc
            """)
    List<ParkingLog> findDueForInspection(ParkingStatus status, Date now, org.springframework.data.domain.Pageable page);

    /** Completed logs missing charges — reconciliation source. */
    List<ParkingLog> findAllByStatusAndParkOutTimeIsNotNullAndParkingChargesIsNull(ParkingStatus status);

    /** Completed logs older than {@code cutoff} — archive candidates. */
    List<ParkingLog> findAllByStatusAndCreatedDateLessThan(ParkingStatus status, Date cutoff);
}
