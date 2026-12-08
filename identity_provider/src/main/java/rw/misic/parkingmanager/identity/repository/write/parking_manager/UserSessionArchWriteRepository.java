package rw.misic.parkingmanager.identity.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSessionArch;

@Repository
public interface UserSessionArchWriteRepository extends JpaRepository<UserSessionArch, String> {
}
