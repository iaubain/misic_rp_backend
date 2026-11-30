package rw.misic.parkingmanager.operations.service.event;

/** Park-out has been stamped. Downstream: compute units + charges. */
public record ParkOutInitiatedEvent(String parkingLogId) {
}
