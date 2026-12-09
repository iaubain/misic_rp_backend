package rw.misic.parkingmanager.location.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.location.models.common.LocationProfile;

import java.util.List;

/**
 * Location module knobs — filter authz, archive cron, probe staleness, batch cap, and
 * per-profile cadence defaults the server echoes back to the mobile.
 */
@Component
@ConfigurationProperties(prefix = "location")
@Getter
@Setter
public class LocationProperties {

    private Filter   filter   = new Filter();
    private Archive  archive  = new Archive();
    private Probe    probe    = new Probe();
    private Batch    batch    = new Batch();
    private Cadence  cadence  = new Cadence();

    @Getter @Setter
    public static class Filter {
        private List<Integer> forbiddenRoleIds = List.of(4);
    }

    @Getter @Setter
    public static class Archive {
        private String cron = "0 */30 * * * *";
        private int keepPerUser = 5;
        private int batchSize = 500;
    }

    @Getter @Setter
    public static class Probe {
        private int    staleMinutes = 60;
        private String templateName = "LOCATION_PROBE";
    }

    @Getter @Setter
    public static class Batch {
        /** Max fixes per {@code /location/batch} call. Mirrors the mobile's local buffer cap. */
        private int maxFixes = 50;
    }

    @Getter @Setter
    public static class Cadence {
        /** Profile used when a session has no {@code location_profile} set. */
        private LocationProfile profileDefault = LocationProfile.SHIFT_BACKGROUND;

        private Profile shiftBackground = new Profile(150, 20, 5);   // 2.5 min, gated
        private Profile dispatchActive  = new Profile( 60,  0, 2);   // 60s, no gating

        @Getter @Setter
        public static class Profile {
            private int seconds;
            private int minMoveMeters;
            private int maxSilenceMinutes;
            public Profile() {}
            public Profile(int seconds, int minMoveMeters, int maxSilenceMinutes) {
                this.seconds = seconds;
                this.minMoveMeters = minMoveMeters;
                this.maxSilenceMinutes = maxSilenceMinutes;
            }
        }
    }
}
