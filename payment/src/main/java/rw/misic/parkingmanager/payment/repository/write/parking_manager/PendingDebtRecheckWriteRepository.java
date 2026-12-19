package rw.misic.parkingmanager.payment.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PendingDebtRecheck;

import java.util.Optional;

@Repository
public interface PendingDebtRecheckWriteRepository extends JpaRepository<PendingDebtRecheck, String> {

    Optional<PendingDebtRecheck> findFirstByParkingLogIdAndDeletedAtIsNull(String parkingLogId);
}
