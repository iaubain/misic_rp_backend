package rw.misic.parkingmanager.operations.service.event;

/**
 * Second park-in attempt for a plate that already has an ONGOING log.
 * Downstream: create a VERIFICATION inspection on the <em>existing</em> log.
 */
public record DuplicateActiveParkDetectedEvent(
        String existingParkingLogId,
        String pendingParkingLogId,
        String vehicleNumberPlate
) {
}
