package rw.misic.parkingmanager.notification.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationMessageLog;

@Repository
public interface NotificationMessageLogWriteRepository extends JpaRepository<NotificationMessageLog, String> {
}
