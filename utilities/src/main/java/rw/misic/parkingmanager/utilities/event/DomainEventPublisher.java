package rw.misic.parkingmanager.utilities.event;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Thin wrapper around Spring's {@link ApplicationEventPublisher}. Exists so producers never
 * import Spring internals directly and so a future addition (e.g. mandatory emit-to-Kafka
 * mirroring, telemetry tagging) can be added in one place without touching call sites.
 */
@Component
public class DomainEventPublisher {

    private final ApplicationEventPublisher delegate;

    public DomainEventPublisher(ApplicationEventPublisher delegate) {
        this.delegate = delegate;
    }

    public void publish(DomainEvent<?> event) {
        delegate.publishEvent(event);
    }
}
