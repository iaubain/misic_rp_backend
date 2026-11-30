package rw.misic.parkingmanager.identity.models.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Validation result. {@code isValid} is always emitted; session / expiry fields
 * are only set for session-bound schemes (e.g. Bearer) and dropped from the JSON
 * when the scheme is stateless (e.g. Basic).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ValidateResponse(
        @JsonProperty("isValid") boolean isValid,
        String sessionId,
        Long expiresAtEpochSec,
        Long remainingSec
) {
}
