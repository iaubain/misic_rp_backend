package rw.misic.parkingmanager.operations.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingDefaults;

import java.util.Optional;

@Repository
public interface ParkingDefaultsWriteRepository extends JpaRepository<ParkingDefaults, String> {

    Optional<ParkingDefaults> findByName(String name);
}
