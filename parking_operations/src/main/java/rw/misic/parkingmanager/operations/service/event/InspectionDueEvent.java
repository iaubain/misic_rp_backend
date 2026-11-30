package rw.misic.parkingmanager.operations.service.event;

import java.util.Date;

/** The inspection scheduler picked a ParkingLog; a new inspection call must be created. */
public record InspectionDueEvent(String parkingLogId, String vehicleNumberPlate, Date inspectionDue) {
}
