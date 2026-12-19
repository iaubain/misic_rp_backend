package rw.misic.parkingmanager.payment.repository.read.parking_manager;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PendingDebtRecheck;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Date;
import java.util.List;

@Repository
public interface PendingDebtRecheckReadRepository
        extends ReadOnlyRepository<PendingDebtRecheck, String> {

    @Query("""
            select r from PendingDebtRecheck r
             where r.deletedAt is null
               and r.dueAt <= :now
             order by r.dueAt asc
            """)
    List<PendingDebtRecheck> findDue(@Param("now") Date now, Pageable pageable);
}
