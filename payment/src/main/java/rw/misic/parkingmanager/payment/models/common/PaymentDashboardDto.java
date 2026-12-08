package rw.misic.parkingmanager.payment.models.common;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

/**
 * Operator dashboard snapshot — counts and sums over a configurable window, plus per-method
 * and per-status breakdowns.
 *
 * <p>For conductors (role 4) the service scopes everything to their own user; for other roles
 * it covers the whole table. The "scoped vs system-wide" distinction is not echoed on the
 * response — the client already knows its own role from the auth payload. This keeps user ids
 * out of serialized output.
 *
 * <p>Both window bounds are formatted with the server's local offset (Africa/Kigali / GMT+2)
 * so clients can read them as local time without converting from UTC "Z" first.
 *
 * @param windowStart inclusive start of the window.
 * @param windowEnd   exclusive end of the window; {@code null} means "no upper bound" — the
 *                    stats include everything from {@code windowStart} to now.
 */
public record PaymentDashboardDto(
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX", timezone = "GMT+2")
        Date          windowStart,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX", timezone = "GMT+2")
        Date          windowEnd,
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
