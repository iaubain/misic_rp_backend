package rw.misic.parkingmanager.payment.service.common;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.identity_util.SessionLite;
import rw.misic.parkingmanager.payment.models.common.PaymentDashboardDto;
import rw.misic.parkingmanager.payment.models.common.PaymentStatus;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PaymentTransactionReadRepository;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Computes the payment dashboard for a given window. Conductors (role 4) see their own
 * activity only — scoping is applied by passing a non-null {@code userId} to each query.
 *
 * <p>Window semantics: {@code from} is inclusive, {@code to} is exclusive. When the caller
 * omits both, we default to {@code [start-of-today, null)} — i.e. today, open-ended on the
 * right so the dashboard keeps including new rows as they land.
 *
 * <p>Six queries total — four counters + two breakdowns — each is a simple indexed sum/count
 * over (status, requested_at, user_id). The compound index on {@code (status, created_date)}
 * already covers most of the access pattern; {@code user_id} is already indexed for conductor
 * scope.
 */
@Service
public class PaymentDashboardService {

    private final PaymentTransactionReadRepository readRepo;
    private final PaymentTransactionAccessGuard guard;

    public PaymentDashboardService(PaymentTransactionReadRepository readRepo,
                                   PaymentTransactionAccessGuard guard) {
        this.readRepo = readRepo;
        this.guard = guard;
    }

    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public PaymentDashboardDto todayFor(String sessionId) {
        return forRange(sessionId, null, null);
    }

    /**
     * Compute the dashboard for an arbitrary window.
     *
     * @param from inclusive lower bound; {@code null} defaults to start-of-today (local tz).
     * @param to   exclusive upper bound; {@code null} means "no upper bound" — includes
     *             everything from {@code from} onwards.
     */
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public PaymentDashboardDto forRange(String sessionId, Date from, Date to) {
        SessionLite session = guard.requireSession(sessionId);
        String scopeUserId = guard.isConductor(session) ? session.userId() : null;

        Date windowStart = from == null ? startOfToday() : from;
        if (to != null && !to.after(windowStart)) {
            throw ApplicationException.badRequest("DASHBOARD_RANGE_INVALID",
                    "'to' must be strictly after 'from'");
        }

        long total   = readRepo.dashboardCount(windowStart, to, scopeUserId);
        long success = readRepo.dashboardCountByStatus(PaymentStatus.SUCCESS, windowStart, to, scopeUserId);
        long pending = readRepo.dashboardCountByStatus(PaymentStatus.PENDING, windowStart, to, scopeUserId)
                + readRepo.dashboardCountByStatus(PaymentStatus.PENDING_UPSTREAM, windowStart, to, scopeUserId);
        long failed  = readRepo.dashboardCountByStatus(PaymentStatus.FAILED, windowStart, to, scopeUserId);

        BigDecimal totalAmt   = readRepo.dashboardSum(windowStart, to, scopeUserId);
        BigDecimal successAmt = readRepo.dashboardSumByStatus(PaymentStatus.SUCCESS, windowStart, to, scopeUserId);

        List<PaymentDashboardDto.MethodStat> byMethod = new ArrayList<>();
        for (Object[] row : readRepo.dashboardByMethod(windowStart, to, scopeUserId)) {
            byMethod.add(new PaymentDashboardDto.MethodStat(
                    (String) row[0],
                    ((Number) row[1]).longValue(),
                    row[2] == null ? BigDecimal.ZERO : (BigDecimal) row[2]));
        }

        List<PaymentDashboardDto.StatusStat> byStatus = new ArrayList<>();
        for (Object[] row : readRepo.dashboardByStatus(windowStart, to, scopeUserId)) {
            byStatus.add(new PaymentDashboardDto.StatusStat(
                    (PaymentStatus) row[0],
                    ((Number) row[1]).longValue(),
                    row[2] == null ? BigDecimal.ZERO : (BigDecimal) row[2]));
        }

        return new PaymentDashboardDto(windowStart, to, total, success, pending, failed,
                totalAmt == null ? BigDecimal.ZERO : totalAmt,
                successAmt == null ? BigDecimal.ZERO : successAmt,
                byMethod, byStatus);
    }

    private static Date startOfToday() {
        return Date.from(LocalDate.now(ZoneId.systemDefault())
                .atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
