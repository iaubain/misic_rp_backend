package rw.misic.parkingmanager.tariff.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.Tariff;

@Repository
public interface TariffWriteRepository extends JpaRepository<Tariff, String> {
}
