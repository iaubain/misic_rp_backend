package rw.misic.parkingmanager.payment.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

import java.util.Map;

/**
 * Minimal payment-initiation payload. The backend picks SYNC or ASYNC dispatch based on the
 * method's kind (CASH → SYNC, MOMO → ASYNC); clients never decide.
 */
public record InitiatePaymentRequest(
        @NotBlank(message = "methodName is required")
        @Schema(example = "CASH_FIELD", description = "PaymentMethod.name from /payment/method/filter")
        String methodName,

        @NotBlank(message = "clientReference is required")
        @Schema(example = "5f9d4b2e-9a3c-4ab0-bc87-18e1cfb93d46",
                description = "Client-generated id for this payment intent. Reuse the same value if the " +
                        "mobile needs to retry (network blip, user double-tap); the server dedupes on " +
                        "(userId, methodName, clientReference) and rejects the second request with " +
                        "PAYMENT_DUPLICATE_REQUEST.")
        String clientReference,

        @Schema(description = "User-submitted key/value pairs; validated against the method's form_config. " +
                "Include `parkingLogId` when the payment is being made against an existing parking log " +
                "(park-out receipt, history-screen top-up, customer returning to clear dues); omit it for " +
                "ad-hoc / casual customer payments.")
        Map<String, Object> form
) {
}
