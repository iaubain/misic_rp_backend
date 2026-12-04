package rw.misic.parkingmanager.payment.models.common;

/**
 * Public-config snapshot the mobile reads at app start to shape its UI — no auth required.
 * Currently just the prepayment flag; future ops-controlled client knobs land here too.
 */
public record PaymentConfigDto(
        boolean prepaymentEnabled
) {
}
