package rw.misic.parkingmanager.payment.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PendingTransactionRecon;

import java.util.Date;

@Repository
public interface PendingTransactionReconWriteRepository
        extends JpaRepository<PendingTransactionRecon, String> {

    /**
     * Hard-delete rows that are either (a) older than the cutoff (gave-up), or (b) already
     * marked {@code done = true} by the recon matcher. Matched rows are kept around just long
     * enough to serve as an audit trail — the cleanup scheduler sweeps them on its next tick.
     */
    @Modifying
    @Query("""
            delete from PendingTransactionRecon r
             where r.reconCreatedAt < :cutoff
                or r.done = true
            """)
    int deleteStale(@Param("cutoff") Date cutoff);
}
