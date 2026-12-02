package rw.misic.parkingmanager.notification_util;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEventPublisher;

import java.util.List;
import java.util.Map;

/**
 * The public API for any module that wants to fire a notification. Wraps a
 * {@link DomainEventPublisher} and emits a {@code DomainEvent<NotificationRequest>}
 * with {@code type="notification.requested"}. The notification module subscribes to
 * {@code notification.*} by default and processes the request (template lookup, placeholder
 * substitution, fan-out across configured kinds).
 *
 * <p>All calls are fire-and-forget. The caller sees no delivery confirmation here — subscribe
 * to {@code notification_messages} rows for that or filter by userId.
 */
@Component
public class NotificationUtil {

    public static final String EVENT_TYPE = "notification.requested";

    private final DomainEventPublisher events;
    private final String source;

    public NotificationUtil(DomainEventPublisher events,
                            @Value("${notification.event.source:${spring.application.name:parkingManager}}") String source) {
        this.events = events;
        this.source = source;
    }

    /** Fire a stored template. Kinds come from the template definition. */
    public void sendTemplated(String templateName, String destination, String userId, Map<String, String> templateValues) {
        NotificationRequest payload = new NotificationRequest(
                templateName, destination, userId, templateValues, null, null, null);
        events.publish(DomainEvent.of(EVENT_TYPE, source, destination, payload));
    }

    /**
     * Fire a one-off message without a stored template. Caller supplies the destination kinds
     * and the final subject + body (no placeholder substitution happens).
     */
    public void sendCustom(List<NotificationKind> kinds, String destination, String userId, String subject, String body) {
        NotificationRequest payload = new NotificationRequest(
                NotificationRequest.CUSTOM_TEMPLATE, destination, userId, null, kinds, subject, body);
        events.publish(DomainEvent.of(EVENT_TYPE, source, destination, payload));
    }
}
