package rw.misic.parkingmanager.operations.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.operations.models.database.parking_manager.VehicleOwnerContact;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Optional;

@Repository
public interface VehicleOwnerContactReadRepository
        extends ReadOnlyRepository<VehicleOwnerContact, String> {

    Optional<VehicleOwnerContact> findByVehicleNumberPlate(String plate);
}
