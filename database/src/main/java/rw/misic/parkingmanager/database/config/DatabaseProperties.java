package rw.misic.parkingmanager.database.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
@ConfigurationProperties(prefix = "database")
@Getter
@Setter
public class DatabaseProperties {

    private ParkingManager parkingManager = new ParkingManager();

    @Getter
    @Setter
    public static class ParkingManager {
        private String poolNamePrefix = "pm";
        private Role write = new Role();
        private Role read = new Role();
    }

    @Getter
    @Setter
    public static class Role {
        private String url;
        private String username;
        private String password;
        private String driverClassName;
        private Hikari hikari = new Hikari();
        private Map<String, String> hibernate = new HashMap<>();
    }

    @Getter
    @Setter
    public static class Hikari {
        private int minimumIdle = 1;
        private int maximumPoolSize = 10;
        private long connectionTimeoutMs = 30_000;
        private long idleTimeoutMs = 600_000;
        private long maxLifetimeMs = 1_800_000;
        private long validationTimeoutMs = 5_000;
        // Bumped from 60s -> 180s to accommodate integration calls where the template-level
        // @Transactional still holds a connection across a slow upstream HTTP round-trip
        // (follow-up: refactor IntegrationCallExecutor to persist the call log in a short
        // TX AFTER the HTTP, not wrap the HTTP in the TX). Until then, 180s gives the
        // KVCS/MoMo check-status templates room to respond without a false-positive leak warn.
        private long leakDetectionThresholdMs = 180_000;
        private long initializationFailTimeoutMs = 10_000;
        private String connectionTestQuery;
        private String schema;
    }
}
