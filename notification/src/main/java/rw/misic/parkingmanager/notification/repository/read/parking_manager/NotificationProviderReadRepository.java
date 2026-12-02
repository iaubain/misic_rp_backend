package rw.misic.parkingmanager.notification.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationProvider;
import rw.misic.parkingmanager.notification_util.NotificationKind;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.List;
import java.util.Optional;

@Repository
public interface NotificationProviderReadRepository
        extends ReadOnlyRepository<NotificationProvider, String>, FilterableRepository<NotificationProvider> {

    Optional<NotificationProvider> findByName(String name);

    List<NotificationProvider> findByKindAndEnabledTrueOrderByPriorityAscNameAsc(NotificationKind kind);
}
