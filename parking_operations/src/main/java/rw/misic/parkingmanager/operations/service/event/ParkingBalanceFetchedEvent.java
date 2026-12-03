package rw.misic.parkingmanager.operations.service.event;

import java.math.BigDecimal;

/**
 * Payload of the {@code parking.ops.balance} DomainEvent — the parking module's
 * translation of a successful/failed {@code misic-get-vehicle-debt} integration call.
 * Consumers (parking's own balance listener, future analytics) react via
 * {@link rw.misic.parkingmanager.utilities.event.DomainEventHandler}.
 *
 * <p>{@code existingBalance} is the absolute debt owed (upstream returns it as a negative
 * number; the bridge flips the sign so stored values are always positive). Null on failure.
 */
public record ParkingBalanceFetchedEvent(
        String      parkingLogId,
        String      vehicleNumberPlate,
        BigDecimal  existingBalance,
        boolean     success,
        String      errorCode,
        String      errorMessage
) {
}
