package rw.misic.parkingmanager.location.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.location.models.database.parking_manager.UserLocation;

@Repository
public interface UserLocationWriteRepository extends JpaRepository<UserLocation, String> {
}
