package rw.misic.parkingmanager.payment.models.common;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

/**
 * Operator dashboard snapshot — today-only counts/sums plus per-method and per-status breakdowns.
 *
 * <p>For conductors (role 4) the service scopes everything to their own user; for other roles
 * it covers the whole table. The "scoped vs system-wide" distinction is not echoed on the
 * response — the client already knows its own role from the auth payload. This keeps user ids
 * out of serialized output.
 *
 * @param windowStart  inclusive start of the window the stats cover (start of today, local).
 */
public record PaymentDashboardDto(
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
