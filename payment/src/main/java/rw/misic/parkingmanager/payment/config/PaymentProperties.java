package rw.misic.parkingmanager.payment.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "payment")
@Getter
@Setter
public class PaymentProperties {

    private StatusCheck statusCheck = new StatusCheck();
    private Recon recon = new Recon();
    private PostSettleRecheck postSettleRecheck = new PostSettleRecheck();

    /**
     * When {@code true}, accept any payment amount — a vehicle may pre-pay beyond its
     * current dues. When {@code false} (default), the payment initiator rejects over-payment:
     * <ul>
     *   <li>Parking-log flow — requires {@code amount ≤ payableAmount} on the row.</li>
     *   <li>Casual flow — upstream dues checked synchronously; positive-balance (credit)
     *       accounts refuse any payment, negative-balance (debt) accounts cap at the absolute
     *       debt.</li>
     * </ul>
     */
    private boolean prepaymentEnabled = false;

    @Getter @Setter
    public static class StatusCheck {
        /** How often the status-check scheduler fires. */
        private long schedulerFixedDelayMs = 30_000;
        /** Max rows to pull per tick. */
        private int  batchSize = 50;
    }

    /**
     * Bulk-reconciliation loop. On every MoMo (MTN/Airtel) payment initiation a row is written
     * to {@code pending_transaction_recon}; a scheduler polls due rows, calls the upstream recon
     * feed scoped to {@code (userId, window)}, and marks matching PaymentTransactions SUCCESS.
     *
     * <p>Switch the whole feature off with {@code payment.recon.enabled=false} — the scheduler
     * bean disappears and the initiator stops writing new pending rows.
     */
    @Getter @Setter
    public static class Recon {
        /** Master kill switch. {@code false} keeps the beans out of the context entirely. */
        private boolean enabled = true;

        /** Integration template that owns the recon HTTP call. Shared with ChargeTransactionService. */
        private String templateName = "misic-payment-recon";

        /** Max pending_recon rows to walk per tick. */
        private int batchSize = 50;

        /** How often the recon scheduler fires. Short interval → row picked up fast, upstream
         *  load grows with the number of outstanding rows. */
        private long schedulerFixedDelayMs = 12_000;
        /** Initial delay before the first tick (give the context time to warm). */
        private long schedulerInitialDelayMs = 60_000;

        /** How often the cleanup scheduler fires. Independent from the main loop. */
        private long cleanupSchedulerFixedDelayMs = 300_000;

        /** When a tick finds no match for a row, bump {@code next_recon = now() + this}. */
        private long missBackoffMs = 60_000;

        /** How long a pending_recon row is kept before cleanup drops it. Matched rows are
         *  deleted immediately regardless of this value. */
        private long expireAfterMs = 3_600_000;

        /** First pending_recon lead time — row inserted with {@code next_recon = now + this}. */
        private long initialReconDelayMs = 60_000;

        /** Recon API window (sent in the HTTP request). startDateTime = createdAt - offset,
         *  endDateTime = createdAt + windowMs. Give the upstream enough slack to match late
         *  confirmation entries. */
        private long apiWindowStartOffsetMs = 12_000;
        private long apiWindowMs = 300_000;

        /** SQL matcher window — a narrower bracket around the txn creation time so we don't
         *  over-match txns from other requests the same user made moments later. */
        private long matchStartOffsetMs = 12_000;
        private long matchEndOffsetMs = 30_000;
    }

    /**
     * Post-payment dues re-check queue. When a payment flips to SUCCESS we enqueue a one-shot
     * re-fetch of the vehicle's upstream dues ~40-60s later so {@code parking_logs.existing_balance}
     * stays fresh while the car is still parked.
     */
    @Getter @Setter
    public static class PostSettleRecheck {
        /** Master kill switch. Keeps the scheduler + enqueue listener out of the context when off. */
        private boolean enabled = true;
        /** Only enqueue for parking-log-driven payments; casual-pay has no log to refresh. */
        private long minDelayMs = 40_000;
        private long maxDelayMs = 60_000;
        /** How often the scheduler sweeps for due rows. */
        private long tickFixedDelayMs = 10_000;
        /** Max rows processed per tick. */
        private int batchSize = 50;
        /** Max attempts per row before we give up and delete it. */
        private int maxAttempts = 1;
    }
}
