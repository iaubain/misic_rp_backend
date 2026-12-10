package rw.misic.parkingmanager.marketplace.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.marketplace.models.database.parking_manager.AppRelease;

@Repository
public interface AppReleaseWriteRepository extends JpaRepository<AppRelease, String> {
}
