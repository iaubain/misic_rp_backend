package rw.misic.parkingmanager.notification.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationMessageLogArch;

@Repository
public interface NotificationMessageLogArchWriteRepository extends JpaRepository<NotificationMessageLogArch, String> {
}
