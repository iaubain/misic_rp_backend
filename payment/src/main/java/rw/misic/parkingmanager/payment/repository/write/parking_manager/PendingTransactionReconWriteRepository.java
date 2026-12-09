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
     * Hard-delete rows whose originating payment is older than the cutoff. Used by the cleanup
     * scheduler to cap how long we keep retrying — the upstream recon feed's own window is a
     * couple of days but we stop asking after an hour (default).
     */
    @Modifying
    @Query("""
            delete from PendingTransactionRecon r
             where r.reconCreatedAt < :cutoff
            """)
    int deleteStale(@Param("cutoff") Date cutoff);
}
