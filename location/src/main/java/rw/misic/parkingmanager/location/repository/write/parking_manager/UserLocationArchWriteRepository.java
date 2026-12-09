package rw.misic.parkingmanager.location.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.location.models.database.parking_manager.UserLocationArch;

@Repository
public interface UserLocationArchWriteRepository extends JpaRepository<UserLocationArch, String> {
}
