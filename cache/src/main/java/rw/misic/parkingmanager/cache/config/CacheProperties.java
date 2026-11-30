package rw.misic.parkingmanager.cache.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "cache")
@Getter
@Setter
public class CacheProperties {

    private Distributed distributed = new Distributed();
    private Local local = new Local();

    @Getter
    @Setter
    public static class Distributed {
        private boolean enabled = false;
    }

    @Getter
    @Setter
    public static class Local {
        private boolean enabled = false;
    }
}
