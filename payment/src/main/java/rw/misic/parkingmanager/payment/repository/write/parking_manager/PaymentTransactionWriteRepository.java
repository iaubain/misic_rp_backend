package rw.misic.parkingmanager.payment.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;

@Repository
public interface PaymentTransactionWriteRepository extends JpaRepository<PaymentTransaction, String> {
}
