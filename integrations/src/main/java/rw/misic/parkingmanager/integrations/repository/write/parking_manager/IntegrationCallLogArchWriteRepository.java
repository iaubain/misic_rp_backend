package rw.misic.parkingmanager.integrations.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.IntegrationCallLogArch;

@Repository
public interface IntegrationCallLogArchWriteRepository extends JpaRepository<IntegrationCallLogArch, String> {
}
