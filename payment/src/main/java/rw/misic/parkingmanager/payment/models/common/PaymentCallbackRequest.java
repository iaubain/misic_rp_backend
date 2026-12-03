package rw.misic.parkingmanager.payment.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * Generic callback body posted by upstream providers after they've processed a payment.
 * Classified against the payment method's {@code callback_mapping}.
 */
public record PaymentCallbackRequest(
        @NotNull @Schema(example = "200", description = "Upstream status code") Integer statusCode,
        @Schema(example = "Payment confirmed", description = "Human-readable message; becomes error_message on non-success")
        String message
) {
}
