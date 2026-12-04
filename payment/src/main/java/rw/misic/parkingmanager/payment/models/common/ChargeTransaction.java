package rw.misic.parkingmanager.payment.models.common;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Shape of a row returned by upstream {@code /payments/paymentTransactions}. Pass-through; we
 * don't normalise or enrich — callers that need channel-kind classification apply the same
 * lowercase-contains rule the mobile app uses ({@code receivedBy} contains "mtn" → MTN,
 * "airtel" → Airtel, "tigo" → Tigo; {@code typeName} contains "cash"/"unknown" → Cash).
 *
 * <p>Upstream also sends {@code initiatedByUserId} and some other internal fields; we drop
 * everything we don't surface so user ids never leak into mobile responses.
 *
 * <p>Fields are nullable on the wire — cash rows carry empty {@code destChargeId} / {@code paidBy},
 * MoMo rows omit {@code typeName}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChargeTransaction(
        Double amount,
        String confirmationTime,
        String destChargeId,
        String id,
        String initiatedBy,
        String numberPlate,
        String paidBy,
        String paymentRef,
        String paymentTime,
        String receivedBy,
        String typeName
) {
}
