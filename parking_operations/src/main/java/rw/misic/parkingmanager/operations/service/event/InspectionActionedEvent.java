package rw.misic.parkingmanager.operations.service.event;

public record InspectionActionedEvent(
        String inspectionId,
        String parkingLogId,
        Action action
) {
    public enum Action { STILL_IN_PARKING, OUT_OF_PARKING }
}
