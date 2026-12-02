package rw.misic.parkingmanager.identity.models.common;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * Payload for rotating the FCM registration token on an existing session without
 * forcing the user to re-authenticate. The field is WRITE_ONLY so Jackson never
 * echoes it back on any API response.
 */
public record UpdateFirebaseTokenRequest(
        @NotBlank(message = "firebaseToken is required")
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        @Schema(example = "fcm_token_abc123",
                description = "New FCM registration token issued by the mobile client")
        String firebaseToken
) {
}
