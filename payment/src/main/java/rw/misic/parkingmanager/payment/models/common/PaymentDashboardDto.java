package rw.misic.parkingmanager.payment.models.common;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

/**
 * Operator dashboard snapshot — today-only counts/sums plus per-method and per-status breakdowns.
 *
 * <p>For conductors (role 4) the service scopes everything to their own {@code userId}; for other
 * roles it covers the whole table.
 *
 * @param scopedToUserId null for system-wide view (non-conductors); set to the current userId
 *                       for conductors so the client can show "my activity" framing.
 * @param windowStart    inclusive start of the window the stats cover (start of today, local).
 */
public record PaymentDashboardDto(
        String        scopedToUserId,
        Date          windowStart,
        long          total,
        long          success,
        long          pending,
        long          failed,
        BigDecimal    totalAmount,
        BigDecimal    successAmount,
        List<MethodStat> byMethod,
        List<StatusStat> byStatus
) {

    public record MethodStat(String methodName, long count, BigDecimal amount) {}

    public record StatusStat(PaymentStatus status, long count, BigDecimal amount) {}
}
