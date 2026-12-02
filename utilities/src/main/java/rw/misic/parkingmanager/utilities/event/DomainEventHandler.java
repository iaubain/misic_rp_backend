package rw.misic.parkingmanager.utilities.event;

import java.util.Set;

/**
 * Explicit, type-safe opt-in for consumers that live outside the pure in-process Spring event
 * path (Kafka listeners, plug-in integrations, cross-module bridges). Register a bean and the
 * {@link DomainEventRouter} picks it up at startup.
 *
 * <p>Spring-internal consumers can continue to use generic {@code @EventListener public void
 * on(DomainEvent<T>)} — Spring 6 resolves the generic parameter correctly. Pick whichever fits:
 * {@code @EventListener} for in-process consumers, this interface for cross-transport.
 *
 * @param <T> expected payload type, must match the shape producers emit for the accepted types
 */
public interface DomainEventHandler<T> {

    /**
     * The event types this handler wants, as glob patterns matched by {@link GlobMatcher}.
     * Examples: {@code "notification.*"}, {@code "parking.**"}, {@code "identity.session.started"}.
     */
    Set<String> acceptedTypes();

    /** Target class of {@link DomainEvent#data} — used by the router to deserialize when needed. */
    Class<T> payloadType();

    void handle(DomainEvent<T> event);

    /** Default name used by observers / logs. Override only if class renames would churn callers. */
    default String handlerName() {
        return getClass().getName();
    }
}
