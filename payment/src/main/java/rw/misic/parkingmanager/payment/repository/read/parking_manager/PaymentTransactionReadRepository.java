package rw.misic.parkingmanager.payment.repository.read.parking_manager;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.payment.models.common.PaymentStatus;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Date;
import java.util.List;

@Repository
public interface PaymentTransactionReadRepository
        extends ReadOnlyRepository<PaymentTransaction, String>, FilterableRepository<PaymentTransaction> {

    /** PENDING_UPSTREAM transactions whose next check-status tick is due. */
    @Query("""
            select t from PaymentTransaction t
             where t.deletedAt is null
               and t.status = :status
               and t.nextCheckStatusAt is not null
               and t.nextCheckStatusAt <= :now
             order by t.nextCheckStatusAt asc
            """)
    List<PaymentTransaction> findDueForStatusCheck(@Param("status") PaymentStatus status,
                                                   @Param("now") Date now,
                                                   Pageable pageable);
}

