package rw.misic.parkingmanager.notification.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationTemplate;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Optional;

@Repository
public interface NotificationTemplateReadRepository
        extends ReadOnlyRepository<NotificationTemplate, String>, FilterableRepository<NotificationTemplate> {

    Optional<NotificationTemplate> findByName(String name);
}
