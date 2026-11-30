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
        private long leakDetectionThresholdMs = 60_000;
        private long initializationFailTimeoutMs = 10_000;
        private String connectionTestQuery;
        private String schema;
    }
}
