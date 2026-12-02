package rw.misic.parkingmanager.notification.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "notification")
@Getter
@Setter
public class NotificationProperties {

    /** How often the loader polls the DB for enabled-flag / config changes. */
    private long refreshIntervalMs = 30_000;

    private Retry retry = new Retry();
    private Archive archive = new Archive();
    private DispatchApi dispatchApi = new DispatchApi();
    private Listener listener = new Listener();

    @Getter @Setter
    public static class Retry {
        /** Only PENDING rows created this many minutes ago (or newer) get retried. */
        private int lookbackMinutes = 30;
        /** Hard cap on attempts before the row flips to EXHAUSTED. */
        private int maxAttempts = 12;
        /** How often the retry scheduler fires. */
        private long schedulerFixedDelayMs = 60_000;
        /** Max rows to pull per tick. */
        private int batchSize = 100;
    }

    @Getter @Setter
    public static class Archive {
        /** Cron for the nightly archive sweep. */
        private String cron = "0 0 2 * * *";
        /** Only terminal rows older than this (minutes) are archived. Zero = any terminal row. */
        private int olderThanMinutes = 60;
        private int batchSize = 500;
    }

    @Getter @Setter
    public static class DispatchApi {
        /** POST /notification/dispatch — leave off in prod. */
        private boolean enabled = false;
    }

    @Getter @Setter
    public static class Listener {
        /**
         * Event types the notification module subscribes to. Glob patterns via
         * {@code *} (one segment) and {@code **} (any trailing). Default: {@code notification.*}
         * which matches any {@code notification.something} event fired via NotificationUtil.
         * <p>Any event in the configured set must carry a {@code NotificationRequest}-shaped
         * payload; incompatible shapes land in the listener's error log and are dropped.
         */
        private java.util.List<String> types = java.util.List.of("notification.*");
    }
}
