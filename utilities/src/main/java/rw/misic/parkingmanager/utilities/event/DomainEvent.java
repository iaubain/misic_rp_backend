package rw.misic.parkingmanager.utilities.event;

import rw.misic.parkingmanager.utilities.UtilIdGenerator;

import java.time.Instant;
import java.util.Map;

/**
 * Transport-agnostic envelope used across Spring internal events, Kafka, FCM, email, and SMS.
 * Field names deliberately match CloudEvents v1 so a future switch to {@code io.cloudevents}
 * is a library-swap, not a schema rewrite.
 *
 * <p>Fire-and-forget by design — no inbox, no at-most-once guarantees. Stateful consumers
 * that need dedup roll their own, keyed on {@link #id} or {@code extensions.idempotencyKey}.
 *
 * @param id              server-stamped UUID
 * @param type            dotted hierarchical name; e.g. {@code parking.inspection.created}
 * @param source          module/service that produced the event; e.g. {@code parkingManager}
 * @param time            producer clock at emission
 * @param subject         aggregate id this event is about (parkingLogId, sessionId…); nullable
 * @param correlationId   id of the event that triggered this one; null for root events
 * @param traceparent     W3C trace context; propagated across Kafka hops; nullable
 * @param datacontenttype default {@code application/json}
 * @param data            typed payload
 * @param extensions      routing hints — see {@link DomainEvents} for conventional keys
 */
public record DomainEvent<T>(
        String  id,
        String  type,
        String  source,
        Instant time,
        String  subject,
        String  correlationId,
        String  traceparent,
        String  datacontenttype,
        T       data,
        Map<String, String> extensions
) {

    public static <T> DomainEvent<T> of(String type, String source, String subject, T data) {
        return new DomainEvent<>(
                UtilIdGenerator.generateUUID(),
                type, source, Instant.now(),
                subject, null, null, "application/json",
                data, Map.of());
    }

    public static <T> DomainEvent<T> of(String type, String source, String subject, T data,
                                        Map<String, String> extensions) {
        return new DomainEvent<>(
                UtilIdGenerator.generateUUID(),
                type, source, Instant.now(),
                subject, null, null, "application/json",
                data, extensions == null ? Map.of() : Map.copyOf(extensions));
    }

    /**
     * Derive a child event — new id + time, preserves correlation + trace context so the whole
     * chain is traceable.
     */
    public <R> DomainEvent<R> derive(String type, R data) {
        return new DomainEvent<>(
                UtilIdGenerator.generateUUID(),
                type, source, Instant.now(),
                subject,
                this.id,                 // this event becomes the child's correlationId
                this.traceparent,
                "application/json",
                data,
                this.extensions == null ? Map.of() : this.extensions);
    }

    /** Convenience for handlers that want an extension by key. Null-safe. */
    public String ext(String key) {
        return extensions == null ? null : extensions.get(key);
    }
}
