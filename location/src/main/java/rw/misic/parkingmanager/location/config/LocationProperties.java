package rw.misic.parkingmanager.location.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Location module knobs — filter authz + archive cron.
 *
 * <p>Prefix {@code location} → env vars like {@code LOCATION_FILTER_FORBIDDEN_ROLE_IDS},
 * {@code LOCATION_ARCHIVE_CRON}, etc.
 */
@Component
@ConfigurationProperties(prefix = "location")
@Getter
@Setter
public class LocationProperties {

    private Filter   filter   = new Filter();
    private Archive  archive  = new Archive();
    private Probe    probe    = new Probe();

    @Getter @Setter
    public static class Probe {
        /** A device is considered "stale" (needs an FCM nudge) when its most recent
         *  fix is older than this many minutes — or has never been recorded.
         *  Default 60 min. */
        private int staleMinutes = 60;
        /** Template name used for the silent FCM push. Must exist in notification_templates. */
        private String templateName = "LOCATION_PROBE";
    }

    @Getter @Setter
    public static class Filter {
        /** Role ids NOT allowed to hit {@code POST /api/v1/location/filter}. Default
         *  blocks conductors (role 4) — operations / supervisors / admins pass through. */
        private List<Integer> forbiddenRoleIds = List.of(4);
    }

    @Getter @Setter
    public static class Archive {
        /** How often the archive sweep runs. Default every 30 min. */
        private String cron = "0 */30 * * * *";
        /** How many most-recent rows to keep in the live table per user. Default 5. */
        private int keepPerUser = 5;
        /** Max rows moved per tick. Prevents a backlog from blowing the TX. */
        private int batchSize = 500;
    }
}
