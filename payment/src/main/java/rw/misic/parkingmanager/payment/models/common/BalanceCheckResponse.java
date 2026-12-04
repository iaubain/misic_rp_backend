package rw.misic.parkingmanager.payment.models.common;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Normalised payload for {@code GET /payment/checkBalance}. {@code balance} is always the
 * absolute amount owed (upstream may signal with a negative number — we flip the sign so
 * callers never have to worry about convention).
 *
 * <p>{@code raw} carries the un-parsed upstream body for forensics; useful when the
 * balance parsing degrades to zero or when ops want to see exactly what the dispatcher
 * returned.
 */
public record BalanceCheckResponse(
        BalanceCheckType type,
        String           account,
        BigDecimal       balance,
        Date             checkedAt,
        String           raw
) {
}
