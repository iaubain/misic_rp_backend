package rw.misic.parkingmanager.identity_util.event;

import java.util.List;

/**
 * Payload of the {@code identity.session.location-probe} DomainEvent — fired by the
 * identity module's {@code LocationProbeScheduler} every N hours. Each event carries
 * one page of currently-active sessions so the location module can decide, per device,
 * whether a fresh FCM {@code LOCATION_PROBE} needs to go out.
 *
 * <p>Pagination lives at the producer: the scheduler fires one event per page rather
 * than one giant event, so a 10k-session deployment doesn't push one 10MB envelope
 * through Spring's event bus.
 *
 * @param pageIndex zero-based page number (for logging / traceability)
 * @param pageSize  page size the producer used
 * @param totalPages total pages this probe sweep was split into (nullable when unknown)
 * @param targets   active sessions in this page
 */
public record SessionLocationProbeBatch(
        int   pageIndex,
        int   pageSize,
        Integer totalPages,
        List<SessionProbeTarget> targets
) {
    public static final String EVENT_TYPE = "identity.session.location-probe";
}
