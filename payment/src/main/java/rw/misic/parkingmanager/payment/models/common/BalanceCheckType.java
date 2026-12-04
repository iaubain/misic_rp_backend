package rw.misic.parkingmanager.payment.models.common;

/**
 * Account-kind discriminator for {@code GET /payment/checkBalance}. Keep the set tight —
 * each entry maps to a specific upstream integration template + parser contract on the
 * service side ({@code BalanceCheckService}).
 */
public enum BalanceCheckType {
    /** Vehicle parking debt — {@code account} is the number plate. */
    VEHICLE
}
