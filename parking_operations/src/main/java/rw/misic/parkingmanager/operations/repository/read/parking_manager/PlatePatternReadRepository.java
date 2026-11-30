package rw.misic.parkingmanager.operations.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.operations.models.database.parking_manager.PlatePattern;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Optional;

@Repository
public interface PlatePatternReadRepository
        extends ReadOnlyRepository<PlatePattern, String>, FilterableRepository<PlatePattern> {

    Optional<PlatePattern> findByCountryCode(String countryCode);
}
