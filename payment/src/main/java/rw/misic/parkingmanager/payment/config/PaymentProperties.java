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

    @Getter @Setter
    public static class StatusCheck {
        /** How often the status-check scheduler fires. */
        private long schedulerFixedDelayMs = 30_000;
        /** Max rows to pull per tick. */
        private int  batchSize = 50;
    }
}
