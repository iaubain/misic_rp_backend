package rw.misic.parkingmanager.operations.service.event;

/** A fresh ONGOING parking log has been persisted. Downstream: resolve + attach tariff. */
public record ParkInInitiatedEvent(String parkingLogId, String vehicleType) {
}
