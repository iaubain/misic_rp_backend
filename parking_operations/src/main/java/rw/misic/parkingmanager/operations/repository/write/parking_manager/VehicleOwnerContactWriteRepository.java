package rw.misic.parkingmanager.operations.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.operations.models.database.parking_manager.VehicleOwnerContact;

import java.util.Optional;

@Repository
public interface VehicleOwnerContactWriteRepository
        extends JpaRepository<VehicleOwnerContact, String> {

    Optional<VehicleOwnerContact> findByVehicleNumberPlate(String plate);
}
