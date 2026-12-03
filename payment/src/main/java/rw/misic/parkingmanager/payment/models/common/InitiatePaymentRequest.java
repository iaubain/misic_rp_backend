package rw.misic.parkingmanager.payment.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

import java.util.Map;

public record InitiatePaymentRequest(
        @NotBlank String methodName,
        @Schema(description = "User-submitted key/value pairs; validated against the method's form_config")
        Map<String, Object> form,
        @Schema(description = "Mode override — ASYNC (default) or SYNC") String mode
) {
}
