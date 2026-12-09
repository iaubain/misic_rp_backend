package rw.misic.parkingmanager.payment.repository.read.parking_manager;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PendingTransactionRecon;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Date;
import java.util.List;

@Repository
public interface PendingTransactionReconReadRepository
        extends ReadOnlyRepository<PendingTransactionRecon, String> {

    @Query("""
            select r from PendingTransactionRecon r
             where r.deletedAt is null
               and r.done = false
               and r.nextRecon <= :now
             order by r.nextRecon asc
            """)
    List<PendingTransactionRecon> findDue(@Param("now") Date now, Pageable pageable);
}
