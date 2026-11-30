package rw.misic.parkingmanager.integrations.common;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Cross-cutting integration configuration — shared by every upstream.
 * Per-upstream settings live inside each integration's own package
 * (e.g. {@code rw.misic.parkingmanager.integrations.misiclegacy.config.MisicLegacyProperties}).
 */
@Component
@ConfigurationProperties(prefix = "integrations")
@Getter
@Setter
public class IntegrationsProperties {

    private Feign feign = new Feign();

    @Getter
    @Setter
    public static class Feign {
        private int connectTimeoutMs = 10_000;
        private int readTimeoutMs = 30_000;
    }
}
