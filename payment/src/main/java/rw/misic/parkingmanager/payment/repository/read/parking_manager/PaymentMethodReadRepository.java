package rw.misic.parkingmanager.payment.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentMethod;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Optional;

@Repository
public interface PaymentMethodReadRepository
        extends ReadOnlyRepository<PaymentMethod, String>, FilterableRepository<PaymentMethod> {
    Optional<PaymentMethod> findByName(String name);
}
