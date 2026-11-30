package rw.misic.parkingmanager.operations.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.operations.models.common.InspectionStatus;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingInspectionCall;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Date;
import java.util.List;

@Repository
public interface ParkingInspectionCallReadRepository
        extends ReadOnlyRepository<ParkingInspectionCall, String>, FilterableRepository<ParkingInspectionCall> {

    /** Past-due inspections still waiting on a response — timeout source. */
    List<ParkingInspectionCall> findAllByInspectionStatusAndInspectionDueLessThan(InspectionStatus status, Date cutoff);

    /** Closed inspections older than {@code cutoff} — archive candidates. */
    List<ParkingInspectionCall> findAllByInspectionStatusNotAndCreatedDateLessThan(InspectionStatus status, Date cutoff);
}
