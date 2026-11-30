package rw.misic.parkingmanager.operations.service.event;

public record TariffAssignedEvent(String parkingLogId, String tariffId) {
}
