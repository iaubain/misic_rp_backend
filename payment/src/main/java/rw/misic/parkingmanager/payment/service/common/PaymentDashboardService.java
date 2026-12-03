package rw.misic.parkingmanager.payment.service.common;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.identity_util.SessionLite;
import rw.misic.parkingmanager.payment.models.common.PaymentDashboardDto;
import rw.misic.parkingmanager.payment.models.common.PaymentStatus;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PaymentTransactionReadRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Computes the payment dashboard for today's transactions. Conductors (role 4) see their own
 * activity only — scoping is applied by passing a non-null {@code userId} to each query.
 *
 * <p>Six queries total — four counters + two breakdowns — each is a simple indexed sum/count
 * over (status, requested_at, user_id). The compound index on
 * {@code (status, created_date)} already covers most of the access pattern; {@code user_id}
 * is already indexed for the conductor scope.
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
        SessionLite session = guard.requireSession(sessionId);
        String scopeUserId = guard.isConductor(session) ? session.userId() : null;
        Date from = startOfToday();

        long total   = readRepo.dashboardCount(from, scopeUserId);
        long success = readRepo.dashboardCountByStatus(PaymentStatus.SUCCESS, from, scopeUserId);
        long pending = readRepo.dashboardCountByStatus(PaymentStatus.PENDING, from, scopeUserId)
                + readRepo.dashboardCountByStatus(PaymentStatus.PENDING_UPSTREAM, from, scopeUserId);
        long failed  = readRepo.dashboardCountByStatus(PaymentStatus.FAILED, from, scopeUserId);

        BigDecimal totalAmt   = readRepo.dashboardSum(from, scopeUserId);
        BigDecimal successAmt = readRepo.dashboardSumByStatus(PaymentStatus.SUCCESS, from, scopeUserId);

        List<PaymentDashboardDto.MethodStat> byMethod = new ArrayList<>();
        for (Object[] row : readRepo.dashboardByMethod(from, scopeUserId)) {
            byMethod.add(new PaymentDashboardDto.MethodStat(
                    (String) row[0],
                    ((Number) row[1]).longValue(),
                    row[2] == null ? BigDecimal.ZERO : (BigDecimal) row[2]));
        }

        List<PaymentDashboardDto.StatusStat> byStatus = new ArrayList<>();
        for (Object[] row : readRepo.dashboardByStatus(from, scopeUserId)) {
            byStatus.add(new PaymentDashboardDto.StatusStat(
                    (PaymentStatus) row[0],
                    ((Number) row[1]).longValue(),
                    row[2] == null ? BigDecimal.ZERO : (BigDecimal) row[2]));
        }

        return new PaymentDashboardDto(scopeUserId, from, total, success, pending, failed,
                totalAmt == null ? BigDecimal.ZERO : totalAmt,
                successAmt == null ? BigDecimal.ZERO : successAmt,
                byMethod, byStatus);
    }

    private static Date startOfToday() {
        return Date.from(LocalDate.now(ZoneId.systemDefault())
                .atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
