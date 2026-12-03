package rw.misic.parkingmanager.integrations.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.IntegrationTemplate;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Optional;

@Repository
public interface IntegrationTemplateReadRepository
        extends ReadOnlyRepository<IntegrationTemplate, String>, FilterableRepository<IntegrationTemplate> {
    Optional<IntegrationTemplate> findByName(String name);
}
