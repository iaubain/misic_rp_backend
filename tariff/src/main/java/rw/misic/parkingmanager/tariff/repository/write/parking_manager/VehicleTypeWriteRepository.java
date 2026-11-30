package rw.misic.parkingmanager.tariff.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.VehicleType;

@Repository
public interface VehicleTypeWriteRepository extends JpaRepository<VehicleType, String> {
}
