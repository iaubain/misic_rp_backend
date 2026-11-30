package rw.misic.parkingmanager.operations.service.event;

import rw.misic.parkingmanager.operations.models.common.InspectionKind;

/** Past-due inspection whose user never responded. Downstream depends on {@code kind}. */
public record InspectionTimedOutEvent(
        String inspectionId,
        String parkingLogId,
        String pendingParkingLogId,
        InspectionKind kind
) {
}
