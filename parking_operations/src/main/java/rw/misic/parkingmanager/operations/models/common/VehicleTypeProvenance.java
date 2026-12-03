package rw.misic.parkingmanager.operations.models.common;

/**
 * Where the park-in vehicle type comes from.
 * <ul>
 *   <li>{@link #UI_PROVIDED} — client sends it on the request; backend substitutes
 *       {@code ParkingDefaults.defaultVehicleTypeName} when the field is null/blank.</li>
 *   <li>{@link #BACKEND_PROVIDED} — backend resolves via an upstream lookup (future wiring).
 *       Until that integration lands, resolution falls through to the same default.</li>
 * </ul>
 */
public enum VehicleTypeProvenance {
    UI_PROVIDED,
    BACKEND_PROVIDED
}
