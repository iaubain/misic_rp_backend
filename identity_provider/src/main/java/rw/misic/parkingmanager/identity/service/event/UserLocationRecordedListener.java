package rw.misic.parkingmanager.identity.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.identity_util.event.UserLocationRecordedEvent;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEventHandler;
import tools.jackson.databind.JsonNode;

import javax.sql.DataSource;
import java.util.Set;

/**
 * Lowest-priority listener for {@code location.user.recorded}. Stores the full fix on
 * {@code user_sessions.last_known_location} so the next probe cycle can skip devices
 * that have just checked in AND so dashboards can render live team positions without
 * joining {@code user_locations}.
 *
 * <p>Uses JDBC rather than the JPA repo so it can't accidentally trigger a
 * session-load path (which could hit a lazy column or cycle with the active-
 * session cache). One tiny indexed UPDATE per event.
 *
 * <p>Marked with {@link Ordered#LOWEST_PRECEDENCE} so any other consumer of
 * the same event runs first — this is housekeeping, not critical path.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class UserLocationRecordedListener implements DomainEventHandler<UserLocationRecordedEvent> {

    private static final Logger log = LoggerFactory.getLogger(UserLocationRecordedListener.class);

    private final JdbcTemplate jdbc;

    public UserLocationRecordedListener(
            @org.springframework.beans.factory.annotation.Qualifier("parkingManagerWriteDataSource")
            DataSource ds) {
        this.jdbc = new JdbcTemplate(ds);
    }

    @Override
    public Set<String> acceptedTypes() {
        return Set.of(UserLocationRecordedEvent.EVENT_TYPE);
    }

    @Override
    public Class<UserLocationRecordedEvent> payloadType() {
        return UserLocationRecordedEvent.class;
    }

    @Override
    public void handle(DomainEvent<UserLocationRecordedEvent> event) {
        UserLocationRecordedEvent payload = event.data();
        if (payload == null || payload.sessionId() == null || payload.sessionId().isBlank()) {
            log.debug("location.user.recorded with no sessionId — ignoring");
            return;
        }
        JsonNode fix = payload.lastKnownLocation();
        // Serialize the full fix JSON to a string so JdbcTemplate binds via setString —
        // MariaDB accepts a JSON scalar that way. If the emitter didn't carry the fix
        // (transitional path), skip the update rather than write null and lose history.
        if (fix == null || fix.isNull()) {
            log.debug("location.user.recorded for session {} has no fix payload — skipping update",
                    payload.sessionId());
            return;
        }
        String fixJson = fix.toString();
        try {
            int updated = jdbc.update(
                    "UPDATE user_sessions SET last_known_location = ?, updated_date = NOW() " +
                            "WHERE id = ? AND deleted_at IS NULL",
                    fixJson, payload.sessionId());
            if (updated == 0) {
                log.debug("location.user.recorded: session {} not found / inactive — no update",
                        payload.sessionId());
            }
        } catch (Exception ex) {
            // Lowest-priority listener — never surface to callers.
            log.warn("failed to stamp last_known_location on session {}: {}",
                    payload.sessionId(), ex.getMessage());
        }
    }
}
