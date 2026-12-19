package rw.misic.parkingmanager.operations.models.common;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import tools.jackson.databind.JsonNode;

/**
 * Typed projection of the upstream {@code misic-subscription-inquiry} body. We store the raw
 * JSON on {@code parking_logs.subscription} so new upstream fields land without a schema change;
 * this record is the stable contract the mobile sees on {@link ParkingLogDto#subscription()}.
 *
 * <p>All fields are {@code @JsonIgnoreProperties(ignoreUnknown = true)} tolerant — if upstream
 * adds a field, the raw column still has it and operators can query via JSON path.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "Vehicle subscription record from upstream.")
public record SubscriptionInfo(
        @Schema(example = "RAK561I")  String plateNum,
        @Schema(example = "ACTIVE", allowableValues = {"ACTIVE", "INACTIVE", "EXPIRED", "CANCELLED"})
        String status,
        @Schema(example = "12080366-RAK561I") String subscriptionId,
        @Schema(example = "2026-12-15T16:46:15Z", description = "ISO-8601 UTC")
        String creationTime,
        @Schema(example = "2027-01-15T21:59:59Z", description = "ISO-8601 UTC; evaluated against now() to decide hasActiveSubscription")
        String expirationTime,
        @Schema(example = "102") String locationId
) {

    /** Null-safe projection from the raw JSON body stored on the parking log. */
    public static SubscriptionInfo from(JsonNode node) {
        if (node == null || node.isNull()) return null;
        return UtilSerializer.fromJsonNode(node, SubscriptionInfo.class);
    }
}
