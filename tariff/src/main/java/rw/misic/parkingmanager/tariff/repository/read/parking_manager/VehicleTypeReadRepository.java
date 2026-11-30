package rw.misic.parkingmanager.tariff.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.VehicleType;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Optional;

@Repository
public interface VehicleTypeReadRepository
        extends ReadOnlyRepository<VehicleType, String>, FilterableRepository<VehicleType> {

    Optional<VehicleType> findByName(String name);
}
