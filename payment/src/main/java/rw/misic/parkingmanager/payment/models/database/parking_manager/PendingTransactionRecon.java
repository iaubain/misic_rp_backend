package rw.misic.parkingmanager.payment.models.database.parking_manager;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;

import java.util.Date;

/**
 * Lightweight "to reconcile" row inserted every time a MoMo (MTN/Airtel) payment is initiated.
 * The recon scheduler picks rows whose {@code nextRecon} is due, calls the upstream recon feed
 * scoped to {@code (userId, createdAt, createdAt + window)}, and matches each returned item back
 * to the corresponding {@link PaymentTransaction} using amount + plate + spAccountId + a tight
 * creation-time window. Matched → transaction flips to SUCCESS and this row is deleted; miss →
 * {@code nextRecon} bumps forward. A separate cleanup job drops rows older than the configured
 * expiry (default 1h).
 *
 * <p>Why this exists instead of just the per-transaction check-status loop: the upstream team
 * hasn't published a per-transaction status API yet, but they do expose a bulk recon endpoint
 * keyed by user + time window. This table gives us somewhere durable to park the "we're still
 * waiting on this one" intent without making it a column on PaymentTransaction itself.
 */
@Entity
@Table(
        name = "pending_transaction_recon",
        indexes = {
                @Index(name = "ix_pending_recon_next", columnList = "next_recon"),
                @Index(name = "ix_pending_recon_user_created", columnList = "user_id, recon_created_at")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class PendingTransactionRecon extends BaseEntity {

    @Column(name = "user_id", length = 120, nullable = false)
    private String userId;

    /** Snapshot of the originating PaymentTransaction's creation time — drives the recon API
     *  window and the SQL matcher's time predicate. Named {@code recon_created_at} to avoid
     *  clashing with the audit {@code created_date} inherited from BaseEntity. */
    @Column(name = "recon_created_at", nullable = false)
    private Date reconCreatedAt;

    @Column(name = "next_recon", nullable = false)
    private Date nextRecon;

    /**
     * Terminal flag — set once the recon matcher has flipped the paired PaymentTransaction to
     * SUCCESS. The row is kept around (not deleted inline) so operators can see "we did
     * reconcile this one" until the cleanup scheduler sweeps it; findDue excludes {@code done}
     * rows, so a matched row is never re-polled.
     */
    @Column(name = "done", nullable = false)
    private boolean done = false;
}
