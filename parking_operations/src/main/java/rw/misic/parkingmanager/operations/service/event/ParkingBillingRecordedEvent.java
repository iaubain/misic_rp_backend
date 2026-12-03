package rw.misic.parkingmanager.operations.service.event;

/**
 * Payload of the {@code parking.ops.billing} DomainEvent — translation of a
 * {@code misic-record-parking-billing} result. {@code upstreamCode} is {@code "100"} on
 * save / {@code "101"} on idempotent duplicate; any other code on this envelope means
 * {@code success=false} and {@link #errorCode()} carries the mapped classification.
 */
public record ParkingBillingRecordedEvent(
        String  parkingLogId,
        String  vehicleNumberPlate,
        boolean success,
        String  upstreamCode,
        String  message,
        String  errorCode,
        String  errorMessage
) {
}
