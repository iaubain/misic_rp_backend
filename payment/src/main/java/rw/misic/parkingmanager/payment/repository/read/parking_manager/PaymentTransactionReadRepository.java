package rw.misic.parkingmanager.payment.repository.read.parking_manager;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.payment.models.common.PaymentStatus;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentTransactionReadRepository
        extends ReadOnlyRepository<PaymentTransaction, String>, FilterableRepository<PaymentTransaction> {

    /** Dedup lookup — one payment intent per (userId, methodName, clientReference) tuple. */
    Optional<PaymentTransaction> findFirstByUserIdAndMethodNameAndClientReference(
            String userId, String methodName, String clientReference);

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

    /**
     * Recon matcher — given one item from the upstream recon feed, find the local payment row that
     * most plausibly initiated it. Predicates are what the ops team agreed catches a MoMo item
     * uniquely in practice:
     * <ol>
     *   <li>{@code created_by = userId} — the conductor who initiated the payment</li>
     *   <li>{@code amount} matches to the cent</li>
     *   <li>{@code destination_ref = numberPlate} — the plate we targeted</li>
     *   <li>{@code created_date} inside a short bracket around the recon item's creation —
     *       bracket widths come from {@code payment.recon.match-{start,end}-offset-ms}</li>
     *   <li>{@code request_context.paymentSPAccountId = paidBy} — the actual MSISDN that paid,
     *       as returned by the gateway</li>
     * </ol>
     * JSON access is native (JSON_UNQUOTE + JSON_EXTRACT) because JPQL can't reach into JSON cols.
     */
    @Query(value = """
            SELECT * FROM payment_transactions
             WHERE deleted_at IS NULL
               AND created_by = :userId
               AND amount = :amount
               AND destination_ref = :numberPlate
               AND created_date BETWEEN :windowStart AND :windowEnd
               AND JSON_UNQUOTE(JSON_EXTRACT(request_context, '$.paymentSPAccountId')) = :paidBy
             ORDER BY created_date ASC
             LIMIT 1
            """, nativeQuery = true)
    Optional<PaymentTransaction> findReconMatch(@Param("userId") String userId,
                                                @Param("amount") BigDecimal amount,
                                                @Param("numberPlate") String numberPlate,
                                                @Param("paidBy") String paidBy,
                                                @Param("windowStart") Date windowStart,
                                                @Param("windowEnd") Date windowEnd);

    /* ---------- dashboard aggregates ---------- */

    /** Count of non-deleted rows in the window; optionally scoped to a userId (null = system-wide). */
    @Query("""
            select count(t) from PaymentTransaction t
             where t.deletedAt is null
               and t.requestedAt >= :from
               and (:to is null or t.requestedAt < :to)
               and (:userId is null or t.userId = :userId)
            """)
    long dashboardCount(@Param("from") Date from, @Param("to") Date to, @Param("userId") String userId);

    /** Count filtered by status. */
    @Query("""
            select count(t) from PaymentTransaction t
             where t.deletedAt is null
               and t.status = :status
               and t.requestedAt >= :from
               and (:to is null or t.requestedAt < :to)
               and (:userId is null or t.userId = :userId)
            """)
    long dashboardCountByStatus(@Param("status") PaymentStatus status,
                                @Param("from") Date from,
                                @Param("to") Date to,
                                @Param("userId") String userId);

    /** Sum of amount in the window (null-safe). */
    @Query("""
            select coalesce(sum(t.amount), 0) from PaymentTransaction t
             where t.deletedAt is null
               and t.requestedAt >= :from
               and (:to is null or t.requestedAt < :to)
               and (:userId is null or t.userId = :userId)
            """)
    BigDecimal dashboardSum(@Param("from") Date from, @Param("to") Date to, @Param("userId") String userId);

    /** Sum of amount filtered by status (null-safe). */
    @Query("""
            select coalesce(sum(t.amount), 0) from PaymentTransaction t
             where t.deletedAt is null
               and t.status = :status
               and t.requestedAt >= :from
               and (:to is null or t.requestedAt < :to)
               and (:userId is null or t.userId = :userId)
            """)
    BigDecimal dashboardSumByStatus(@Param("status") PaymentStatus status,
                                    @Param("from") Date from,
                                    @Param("to") Date to,
                                    @Param("userId") String userId);

    /**
     * Per-method breakdown. Each row is {@code [methodName (String), count (Long), sumAmount (BigDecimal)]}.
     */
    @Query("""
            select t.methodName, count(t), coalesce(sum(t.amount), 0) from PaymentTransaction t
             where t.deletedAt is null
               and t.requestedAt >= :from
               and (:to is null or t.requestedAt < :to)
               and (:userId is null or t.userId = :userId)
             group by t.methodName
             order by count(t) desc
            """)
    List<Object[]> dashboardByMethod(@Param("from") Date from, @Param("to") Date to, @Param("userId") String userId);

    /** Per-status breakdown. Rows: {@code [status (PaymentStatus), count (Long), sumAmount (BigDecimal)]}. */
    @Query("""
            select t.status, count(t), coalesce(sum(t.amount), 0) from PaymentTransaction t
             where t.deletedAt is null
               and t.requestedAt >= :from
               and (:to is null or t.requestedAt < :to)
               and (:userId is null or t.userId = :userId)
             group by t.status
             order by count(t) desc
            """)
    List<Object[]> dashboardByStatus(@Param("from") Date from, @Param("to") Date to, @Param("userId") String userId);
}

