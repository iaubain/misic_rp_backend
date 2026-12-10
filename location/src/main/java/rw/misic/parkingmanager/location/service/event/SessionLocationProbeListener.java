package rw.misic.parkingmanager.location.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.identity_util.event.SessionLocationProbeBatch;
import rw.misic.parkingmanager.identity_util.event.SessionProbeTarget;
import rw.misic.parkingmanager.location.config.LocationProperties;
import rw.misic.parkingmanager.location.models.database.parking_manager.UserLocation;
import rw.misic.parkingmanager.location.repository.read.parking_manager.UserLocationReadRepository;
import rw.misic.parkingmanager.notification_util.NotificationRequest;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEventHandler;

import java.time.Duration;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Listens for {@code identity.session.location-probe} batches. For each session target
 * in the batch, checks the device's most recent {@link UserLocation}. If it's older
 * than {@code location.probe.stale-minutes} (or doesn't exist at all), fires a
 * {@code DomainEvent<NotificationRequest>} targeting the device's firebase token so
 * the notification pipeline pushes an FCM {@code LOCATION_PROBE}.
 *
 * <p>Fire-and-forget — nothing in this module waits for the FCM result. The mobile
 * either acks by posting a fresh fix (which updates {@code location_update_timestamp}
 * via the identity listener) or doesn't, and the next probe cycle will try again.
 */
@Component
public class SessionLocationProbeListener implements DomainEventHandler<SessionLocationProbeBatch> {

    private static final Logger log = LoggerFactory.getLogger(SessionLocationProbeListener.class);
    private static final String SOURCE = "location";

    private final UserLocationReadRepository readRepo;
    private final ApplicationEventPublisher  events;
    private final LocationProperties         props;

    public SessionLocationProbeListener(UserLocationReadRepository readRepo,
                                        ApplicationEventPublisher events,
                                        LocationProperties props) {
        this.readRepo = readRepo;
        this.events = events;
        this.props = props;
    }

    @Override
    public Set<String> acceptedTypes() {
        return Set.of(SessionLocationProbeBatch.EVENT_TYPE);
    }

    @Override
    public Class<SessionLocationProbeBatch> payloadType() {
        return SessionLocationProbeBatch.class;
    }

    @Override
    public void handle(DomainEvent<SessionLocationProbeBatch> event) {
        SessionLocationProbeBatch batch = event.data();
        if (batch == null || batch.targets() == null || batch.targets().isEmpty()) return;

        LocationProperties.Probe cfg = props.getProbe();
        Date cutoff = new Date(System.currentTimeMillis()
                - Duration.ofMinutes(Math.max(0, cfg.getStaleMinutes())).toMillis());

        int probed = 0, skipped = 0, noToken = 0, saver = 0;
        for (SessionProbeTarget t : batch.targets()) {
            if (t.deviceSerialNumber() == null || t.deviceSerialNumber().isBlank()) {
                skipped++;
                continue;
            }
            // Fetch the most recent row once — reused for both staleness and powerMode checks.
            Optional<UserLocation> latest = readRepo
                    .findFirstByDeviceSerialNumberOrderByCreatedDateDesc(t.deviceSerialNumber());
            if (isInSaverMode(latest)) {
                // Honor OS battery saver — don't nudge a device that's trying to sleep.
                saver++;
                continue;
            }
            if (!isStale(t, latest, cutoff)) {
                skipped++;
                continue;
            }
            if (t.firebaseToken() == null || t.firebaseToken().isBlank()) {
                noToken++;
                continue;
            }
            fireProbe(t);
            probed++;
        }
        log.info("location probe batch page={}/{}: probed={}, fresh={}, no-token={}, saver={}",
                batch.pageIndex(), batch.totalPages(), probed, skipped, noToken, saver);
    }

    /** True if the device's most-recent fix is older than the cutoff, or no fix exists. */
    private static boolean isStale(SessionProbeTarget t, Optional<UserLocation> latest, Date cutoff) {
        // Prefer the session's tracked fix (written by the lowest-priority identity listener) —
        // reading capturedAt from the JSON saves a round trip to user_locations in the common case.
        Date tracked = capturedAt(t.lastKnownLocation());
        if (tracked != null) return tracked.before(cutoff);
        return latest.map(u -> u.getCreatedDate().before(cutoff)).orElse(true);
    }

    private static Date capturedAt(tools.jackson.databind.JsonNode fix) {
        if (fix == null || fix.isNull()) return null;
        tools.jackson.databind.JsonNode ts = fix.get("capturedAt");
        if (ts == null || ts.isNull()) return null;
        String raw = ts.asString();
        if (raw == null || raw.isBlank()) return null;
        try {
            return Date.from(java.time.Instant.parse(raw.trim()));
        } catch (java.time.format.DateTimeParseException ex) {
            return null;
        }
    }

    /** True when the most recent fix's device.powerMode is SAVER. */
    private static boolean isInSaverMode(Optional<UserLocation> latest) {
        return latest.map(u -> {
            if (u.getDevice() == null) return false;
            var mode = u.getDevice().get("powerMode");
            if (mode == null || mode.isNull()) return false;
            return "SAVER".equalsIgnoreCase(mode.asText());
        }).orElse(false);
    }

    private void fireProbe(SessionProbeTarget t) {
        // LOCATION_PROBE is a silent FCM — no title/body copy to render; data-only
        // payload the mobile keys on to post a fresh location immediately.
        Map<String, String> values = new LinkedHashMap<>();
        values.put("sessionId", t.sessionId() == null ? "" : t.sessionId());
        values.put("deviceSerialNumber", t.deviceSerialNumber());
        values.put("eventId", "probe-" + System.currentTimeMillis());

        NotificationRequest req = new NotificationRequest(
                props.getProbe().getTemplateName(),
                t.firebaseToken(),
                t.userId(),
                values,
                null, null, null
        );
        events.publishEvent(DomainEvent.of(
                "notification.location.probe",
                SOURCE,
                t.sessionId(),
                req
        ));
    }
}
