package rw.misic.parkingmanager.payment.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "payment")
@Getter
@Setter
public class PaymentProperties {

    private StatusCheck statusCheck = new StatusCheck();

    /**
     * When {@code true}, accept any payment amount — a vehicle may pre-pay beyond its
     * current dues. When {@code false} (default), the payment initiator rejects over-payment:
     * <ul>
     *   <li>Parking-log flow — requires {@code amount ≤ payableAmount} on the row.</li>
     *   <li>Casual flow — upstream dues checked synchronously; positive-balance (credit)
     *       accounts refuse any payment, negative-balance (debt) accounts cap at the absolute
     *       debt.</li>
     * </ul>
     */
    private boolean prepaymentEnabled = false;

    @Getter @Setter
    public static class StatusCheck {
        /** How often the status-check scheduler fires. */
        private long schedulerFixedDelayMs = 30_000;
        /** Max rows to pull per tick. */
        private int  batchSize = 50;
    }
}
