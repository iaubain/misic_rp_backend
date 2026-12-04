package rw.misic.parkingmanager.payment.models.common;

/**
 * Shape of a row returned by upstream {@code /payments/paymentTransactions}. Pass-through; we
 * don't normalise or enrich — callers that need channel-kind classification apply the same
 * lowercase-contains rule the mobile app uses ({@code receivedBy} contains "mtn" → MTN,
 * "airtel" → Airtel, "tigo" → Tigo; {@code typeName} contains "cash"/"unknown" → Cash).
 *
 * <p>Fields are nullable on the wire — cash rows carry empty {@code destChargeId} / {@code paidBy},
 * MoMo rows omit {@code typeName}.
 */
public record ChargeTransaction(
        Double amount,
        String confirmationTime,
        String destChargeId,
        String id,
        String initiatedBy,
        String initiatedByUserId,
        String numberPlate,
        String paidBy,
        String paymentRef,
        String paymentTime,
        String receivedBy,
        String typeName
) {
}
