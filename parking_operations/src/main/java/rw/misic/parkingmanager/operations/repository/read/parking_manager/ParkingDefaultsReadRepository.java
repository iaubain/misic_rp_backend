package rw.misic.parkingmanager.operations.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingDefaults;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Optional;

@Repository
public interface ParkingDefaultsReadRepository
        extends ReadOnlyRepository<ParkingDefaults, String> {

    Optional<ParkingDefaults> findByName(String name);
}
