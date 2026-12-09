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
