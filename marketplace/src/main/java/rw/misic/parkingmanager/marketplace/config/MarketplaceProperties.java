package rw.misic.parkingmanager.marketplace.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "marketplace")
@Getter
@Setter
public class MarketplaceProperties {

    private CheckLog checkLog = new CheckLog();

    @Getter @Setter
    public static class CheckLog {
        /** Write a row per {@code checkUpdate} hit. Default ON. Flip off if per-check volume
         *  starts to dominate the write pool. */
        private boolean enabled = true;
    }
}
