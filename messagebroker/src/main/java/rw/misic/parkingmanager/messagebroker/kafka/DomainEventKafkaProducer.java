package rw.misic.parkingmanager.messagebroker.kafka;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEvents;

import java.nio.charset.StandardCharsets;

/**
 * Publishes a {@link DomainEvent} to the Kafka topic for its {@code source}:
 * {@code {source}.events}. CloudEvents-compatible headers mirror the envelope so
 * consumers can filter without deserializing the body.
 *
 * <p>Wired only when a real {@link KafkaTemplate} bean exists AND
 * {@code messagebroker.kafka.enabled=true} — so unit tests and non-Kafka deployments
 * are unaffected by the skeleton.
 */
@Component
@ConditionalOnBean(KafkaTemplate.class)
@ConditionalOnProperty(prefix = "messagebroker.kafka", name = "enabled", havingValue = "true")
public class DomainEventKafkaProducer {

    private static final Logger log = LoggerFactory.getLogger(DomainEventKafkaProducer.class);

    private final KafkaTemplate<String, String> template;

    @SuppressWarnings({"unchecked", "rawtypes"})
    public DomainEventKafkaProducer(KafkaTemplate template) {
        this.template = template;
    }

    public void emit(DomainEvent<?> event) {
        String topic = event.source() + ".events";
        String key = chooseKey(event);
        String body = UtilSerializer.toJsonString(event);
        ProducerRecord<String, String> record = new ProducerRecord<>(topic, null, key, body);
        headers(event).forEach(record.headers()::add);
        template.send(record);
        log.debug("emitted {} to {} (key={})", event.type(), topic, key);
    }

    private static String chooseKey(DomainEvent<?> event) {
        String idemp = event.ext(DomainEvents.EXT_IDEMPOTENCY_KEY);
        if (idemp != null && !idemp.isBlank()) return idemp;
        if (event.subject() != null && !event.subject().isBlank()) return event.subject();
        return event.id();
    }

    private static Iterable<RecordHeader> headers(DomainEvent<?> event) {
        return java.util.List.of(
                header("ce_id",              event.id()),
                header("ce_type",            event.type()),
                header("ce_source",          event.source()),
                header("ce_time",            event.time() != null ? event.time().toString() : null),
                header("ce_subject",         event.subject()),
                header("ce_traceparent",     event.traceparent()),
                header("ce_datacontenttype", event.datacontenttype())
        );
    }

    private static RecordHeader header(String name, String value) {
        return new RecordHeader(name,
                value == null ? new byte[0] : value.getBytes(StandardCharsets.UTF_8));
    }
}
