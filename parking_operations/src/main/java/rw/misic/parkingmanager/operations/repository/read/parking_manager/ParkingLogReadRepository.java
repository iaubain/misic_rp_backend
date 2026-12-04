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

    /**
     * Same-user duplicate guard — a conductor hitting park-in twice for the same plate should
     * find their own ONGOING row and get rejected, rather than landing a second
     * VERIFICATION_REQUIRED row and firing a verification inspection on themselves.
     */
    Optional<ParkingLog> findFirstByVehicleNumberPlateAndCreatedByAndStatusOrderByParkInTimeDesc(
            String plate, String createdBy, ParkingStatus status);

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

    /**
     * Completed logs that never had their billing confirmed yet — pre-archive retry picks
     * these up for a final attempt before {@link rw.misic.parkingmanager.operations.service.scheduler.EndOfDayArchiveScheduler}
     * moves them to the arch table.
     */
    @Query("""
            select pl from ParkingLog pl
            where pl.status = :status
              and pl.billingRecorded = false
              and pl.parkingChargeId is not null
              and pl.parkOutTime <= :olderThan
            order by pl.parkOutTime asc
            """)
    List<ParkingLog> findBillingRetryCandidates(ParkingStatus status, Date olderThan,
                                                org.springframework.data.domain.Pageable page);
}
