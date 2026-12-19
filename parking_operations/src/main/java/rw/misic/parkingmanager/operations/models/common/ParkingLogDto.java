package rw.misic.parkingmanager.operations.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.tariff.models.database.parking_manager.Tariff;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Mobile-facing projection of {@link ParkingLog}. Carries only what a client needs to show
 * a log row — no session, no billing internals, no soft-delete flags.
 *
 * <p>The session objects on {@code ParkingLog} contain the conductor's full profile (user id,
 * msisdn, legal name, role, device fingerprint). That's internal data and must not leak to
 * peer-facing responses. Return this DTO from any endpoint a mobile client consumes.
 *
 * <p>{@code vehicleTariffType} is the tariff-row id (string) for traceability; look up details
 * via the tariff endpoints if you need the config.
 */
@Schema(description = "Parking-log projection — flat facts, no session info.")
public record ParkingLogDto(
        String id,
        String vehicleNumberPlate,
        String vehicleType,
        String vehicleTariffType,
        ParkingStatus status,
        Date parkInTime,
        Date parkOutTime,
        String parkInSessionId,
        String parkOutSessionId,
        Integer parkUnitSpent,
        BigDecimal parkingCharges,
        BigDecimal existingBalance,
        BigDecimal payableAmount,
        String parkingChargeId,
        Date balanceFetchedAt,
        Date nextInspectionDue,
        JsonNode actions,
        SubscriptionInfo subscription,
        Date subscriptionFetchedAt,
        boolean hasActiveSubscription,
        Integer parkInLocationId,
        Integer parkOutLocationId,
        Date createdDate,
        Date updatedDate
) {
    public static ParkingLogDto from(ParkingLog pl) {
        if (pl == null) return null;
        Tariff tariff = pl.getVehicleTariffType();
        UserSession inSess  = pl.getParkInSession();
        UserSession outSess = pl.getParkOutSession();
        return new ParkingLogDto(
                pl.getId(),
                pl.getVehicleNumberPlate(),
                pl.getVehicleType(),
                tariff  == null ? null : tariff.getId(),
                pl.getStatus(),
                pl.getParkInTime(),
                pl.getParkOutTime(),
                inSess  == null ? null : inSess.getId(),
                outSess == null ? null : outSess.getId(),
                pl.getParkUnitSpent(),
                pl.getParkingCharges(),
                pl.getExistingBalance(),
                pl.getPayableAmount(),
                pl.getParkingChargeId(),
                pl.getBalanceFetchedAt(),
                pl.getNextInspectionDue(),
                pl.getActions(),
                SubscriptionInfo.from(pl.getSubscription()),
                pl.getSubscriptionFetchedAt(),
                pl.hasActiveSubscription(),
                pl.getParkInLocationId(),
                pl.getParkOutLocationId(),
                pl.getCreatedDate(),
                pl.getUpdatedDate()
        );
    }
}
