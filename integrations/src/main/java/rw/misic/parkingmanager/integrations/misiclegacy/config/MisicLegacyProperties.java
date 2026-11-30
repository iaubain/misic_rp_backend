package rw.misic.parkingmanager.integrations.misiclegacy.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Per-upstream configuration for the MISIC legacy stack (KVCSUsersManager
 * and KVCSUsersManagerV3). URL values are env-driven; see dev.env.
 */
@Component
@ConfigurationProperties(prefix = "integrations.misiclegacy")
@Getter
@Setter
public class MisicLegacyProperties {

    /** Full URL for the Authenticate POST. */
    private String authenticateUrl;

    /** URL template for the field-agent GET. {@code %s} is the MSISDN. */
    private String fieldAgentUrlTemplate;
}
