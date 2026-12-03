package rw.misic.parkingmanager.payment.models.common;

/**
 * Lifecycle of a payment transaction.
 * <ul>
 *   <li>{@code PENDING} — created, integration call fired, awaiting result.</li>
 *   <li>{@code PENDING_UPSTREAM} — integration returned a "still processing" shape (e.g. MoMo
 *       "301 Transaction en cours"); the upstream will push a final outcome later via webhook
 *       or a polling step.</li>
 *   <li>{@code SUCCESS} — integration reported success and the response mapper surfaced a ref.</li>
 *   <li>{@code FAILED} — integration reported a permanent / exhausted failure.</li>
 * </ul>
 */
public enum PaymentStatus {
    PENDING,
    PENDING_UPSTREAM,
    SUCCESS,
    FAILED
}
