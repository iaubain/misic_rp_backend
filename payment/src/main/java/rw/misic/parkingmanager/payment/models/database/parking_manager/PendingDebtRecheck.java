package rw.misic.parkingmanager.payment.models.database.parking_manager;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;

import java.util.Date;

/**
 * Outbox of "re-check vehicle dues ~1 minute after this payment settled". The parking log's
 * cached {@code existing_balance} goes stale the moment MoMo/CASH settle; this row drives the
 * async recheck. Durable so a restart doesn't drop in-flight timers (vs {@code TaskScheduler.schedule}).
 *
 * <p>Deduped on {@code parkingLogId} — rapid repeat payments on the same log collapse into one
 * queued recheck.
 */
@Entity
@Table(
        name = "pending_debt_recheck",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_pending_debt_recheck_log",
                columnNames = "parking_log_id"
        ),
        indexes = {
                @Index(name = "ix_pending_debt_recheck_due", columnList = "due_at")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class PendingDebtRecheck extends BaseEntity {

    @Column(name = "parking_log_id", nullable = false, length = 120)
    private String parkingLogId;

    @Column(name = "plate", length = 32)
    private String plate;

    @Column(name = "due_at", nullable = false)
    private Date dueAt;

    @Column(name = "attempts", nullable = false)
    private int attempts = 0;
}
