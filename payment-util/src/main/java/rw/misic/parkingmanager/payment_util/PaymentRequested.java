package rw.misic.parkingmanager.payment_util;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Payload of {@code DomainEvent<PaymentRequested>} (type = {@code payment.request.processed}).
 * Emitted by the payment module after the integration pipeline has returned, so other modules
 * (notification, analytics…) can react to the final payment outcome without reaching into
 * payment tables.
 *
 * <p>For INITIATED state → not emitted; only emitted when the transaction leaves PENDING.
 */
public record PaymentRequested(
        String  transactionId,
        String  methodName,
        String  kind,              // CASH | MOMO | …
        BigDecimal amount,
        String  destinationRef,    // destAccountId / destChargeId / plate — module-specific
        String  userId,
        String  status,            // SUCCESS | FAILED | PENDING_UPSTREAM
        String  upstreamRef,       // extracted via response_mapping
        String  errorCode,
        String  errorMessage,
        Map<String, Object> mappedResponse
) {
}
