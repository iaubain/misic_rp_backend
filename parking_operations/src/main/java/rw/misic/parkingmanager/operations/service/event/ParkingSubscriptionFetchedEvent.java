package rw.misic.parkingmanager.operations.service.event;

import tools.jackson.databind.JsonNode;

/**
 * Fired when the upstream {@code misic-subscription-inquiry} call for a park-in lands. Carries
 * the raw body so the listener can stamp it on the parking log unchanged — the "is it active"
 * decision stays on the entity (time-sensitive, recomputed on every read).
 *
 * <p>{@code subscription} is null when the call failed or returned 200 with an empty body;
 * listeners should treat that as "no subscription on file" and not overwrite a prior value.
 */
public record ParkingSubscriptionFetchedEvent(
        String   parkingLogId,
        String   vehicleNumberPlate,
        JsonNode subscription,
        boolean  success,
        String   errorCode,
        String   errorMessage
) {
}
