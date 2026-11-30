package rw.misic.parkingmanager.operations.models.common;

/**
 * REGULAR = periodic "is-vehicle-still-parked" check.
 * VERIFICATION = one-off, fired when a second user tries to park the same plate;
 * asks the FIRST user to confirm whether the vehicle is still with them.
 */
public enum InspectionKind {
    REGULAR,
    VERIFICATION
}
