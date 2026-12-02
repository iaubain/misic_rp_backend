package rw.misic.parkingmanager.utilities.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Set;

/**
 * Collects all {@link DomainEventHandler} beans and routes events to those whose
 * {@link DomainEventHandler#acceptedTypes} match the event's type. Fire-and-forget: no
 * inbox, no retry, no ordering guarantees across handlers.
 *
 * <p>Two entry points:
 * <ul>
 *   <li>{@link #dispatch(DomainEvent)} — in-process publish via Spring's event multicaster.
 *       Hooks into the same bean as {@code @EventListener public void on(DomainEvent<T>)}
 *       so producers don't need to know which style a consumer uses.</li>
 *   <li>{@link #dispatchRaw(DomainEvent)} — for transports that deliver an already-decoded
 *       envelope whose {@code data} is still a {@link JsonNode}. The router materializes
 *       each handler's {@code payloadType} on its behalf.</li>
 * </ul>
 */
@Component
public class DomainEventRouter {

    private static final Logger log = LoggerFactory.getLogger(DomainEventRouter.class);

    private final List<DomainEventHandler<?>> handlers;

    public DomainEventRouter(List<DomainEventHandler<?>> handlers) {
        this.handlers = handlers;
        if (log.isInfoEnabled()) {
            handlers.forEach(h -> log.info("registered DomainEventHandler {} accepting {}",
                    h.handlerName(), h.acceptedTypes()));
        }
    }

    /**
     * In-process: {@link DomainEventPublisher#publish} fires the event through Spring; this
     * listener catches it and fans out to opt-in {@link DomainEventHandler} beans. Handlers
     * that rely on generic {@code @EventListener} resolution are unaffected — Spring dispatches
     * to them in parallel on the same event.
     */
    @EventListener
    public void dispatch(DomainEvent<?> event) {
        for (DomainEventHandler<?> h : handlers) {
            if (!matches(h.acceptedTypes(), event.type())) continue;
            try {
                @SuppressWarnings({"unchecked", "rawtypes"})
                DomainEventHandler raw = h;
                raw.handle(coerce(event, h.payloadType()));
            } catch (Exception ex) {
                log.warn("handler {} failed on event {} ({}): {}",
                        h.handlerName(), event.id(), event.type(), ex.toString());
            }
        }
    }

    /**
     * For Kafka / remote transports: the envelope arrives JSON-decoded but {@code data} is
     * still a raw {@link JsonNode}. The router materializes it per-handler.
     */
    public void dispatchRaw(DomainEvent<JsonNode> envelope) {
        for (DomainEventHandler<?> h : handlers) {
            if (!matches(h.acceptedTypes(), envelope.type())) continue;
            try {
                Object data = envelope.data() == null
                        ? null
                        : UtilSerializer.fromJsonNode(envelope.data(), h.payloadType());
                DomainEvent<?> typed = new DomainEvent<>(
                        envelope.id(), envelope.type(), envelope.source(), envelope.time(),
                        envelope.subject(), envelope.correlationId(), envelope.traceparent(),
                        envelope.datacontenttype(), data, envelope.extensions());
                @SuppressWarnings({"unchecked", "rawtypes"})
                DomainEventHandler raw = h;
                raw.handle(typed);
            } catch (Exception ex) {
                log.warn("handler {} failed on raw event {} ({}): {}",
                        h.handlerName(), envelope.id(), envelope.type(), ex.toString());
            }
        }
    }

    private static boolean matches(Set<String> patterns, String type) {
        if (patterns == null || patterns.isEmpty()) return false;
        for (String p : patterns) {
            if (GlobMatcher.matches(p, type)) return true;
        }
        return false;
    }

    /**
     * If the event's {@code data} is already the target type (or compatible), reuse it;
     * otherwise coerce via Jackson. Avoids an unnecessary serialize/deserialize round-trip
     * for in-process events.
     */
    @SuppressWarnings("unchecked")
    private static <T> DomainEvent<T> coerce(DomainEvent<?> event, Class<T> target) {
        Object data = event.data();
        if (data == null || target.isInstance(data)) {
            return (DomainEvent<T>) event;
        }
        T converted = UtilSerializer.fromJsonNode(UtilSerializer.toJsonNode(data), target);
        return new DomainEvent<>(
                event.id(), event.type(), event.source(), event.time(),
                event.subject(), event.correlationId(), event.traceparent(),
                event.datacontenttype(), converted, event.extensions());
    }
}
