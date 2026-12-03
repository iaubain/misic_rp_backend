package rw.misic.parkingmanager.payment.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

@Repository
public interface PaymentTransactionReadRepository
        extends ReadOnlyRepository<PaymentTransaction, String>, FilterableRepository<PaymentTransaction> {
}
