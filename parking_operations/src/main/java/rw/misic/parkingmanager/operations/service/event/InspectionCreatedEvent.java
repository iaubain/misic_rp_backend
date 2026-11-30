package rw.misic.parkingmanager.operations.service.event;

import rw.misic.parkingmanager.operations.models.common.InspectionKind;

public record InspectionCreatedEvent(String inspectionId, String parkingLogId, InspectionKind kind) {
}
