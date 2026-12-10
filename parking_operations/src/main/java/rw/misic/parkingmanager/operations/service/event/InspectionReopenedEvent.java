package rw.misic.parkingmanager.operations.service.event;

import rw.misic.parkingmanager.operations.models.common.InspectionKind;

/**
 * Fired when an inspection that had been AUTO_COMPLETED is flipped back to ONGOING — either by
 * an operator action or because the conductor acknowledged it after the timeout. Mirrors
 * {@link InspectionCreatedEvent}'s shape so listeners (today: the FCM bridge) can treat creation
 * and reopen uniformly without duplicating logic.
 */
public record InspectionReopenedEvent(String inspectionId, String parkingLogId, InspectionKind kind) {
}
