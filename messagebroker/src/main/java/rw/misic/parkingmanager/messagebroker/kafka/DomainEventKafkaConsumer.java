package rw.misic.parkingmanager.messagebroker.kafka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEventRouter;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;

/**
 * Minimal Kafka consumer skeleton for cross-service {@link DomainEvent}s. Listens to the
 * topic pattern {@code *.events} (one topic per producing source), deserializes each record
 * into a raw {@code DomainEvent<JsonNode>}, and hands off to {@link DomainEventRouter}
 * for per-handler typed dispatch.
 *
 * <p>Opt-in via {@code messagebroker.kafka.enabled=true} + a real {@link KafkaTemplate}
 * bean. Off by default; local dev / unit tests boot without Kafka.
 */
@Component
@ConditionalOnBean(KafkaTemplate.class)
@ConditionalOnProperty(prefix = "messagebroker.kafka", name = "enabled", havingValue = "true")
public class DomainEventKafkaConsumer {

    private static final Logger log = LoggerFactory.getLogger(DomainEventKafkaConsumer.class);
    private static final TypeReference<DomainEvent<JsonNode>> ENVELOPE =
            new TypeReference<>() {};

    private final DomainEventRouter router;

    public DomainEventKafkaConsumer(DomainEventRouter router) {
        this.router = router;
    }

    @KafkaListener(
            topicPattern = "${messagebroker.kafka.topic-pattern:.*\\.events}",
            groupId = "${messagebroker.kafka.consumer-group:parking-manager}",
            autoStartup = "${messagebroker.kafka.consumer-autostart:true}"
    )
    public void onMessage(String rawJson) {
        try {
            DomainEvent<JsonNode> envelope = UtilSerializer.fromJsonString(rawJson, ENVELOPE);
            if (envelope == null) return;
            router.dispatchRaw(envelope);
        } catch (Exception ex) {
            log.warn("kafka domain-event consumer: dropping malformed record ({}): {}",
                    ex.getClass().getSimpleName(), ex.getMessage());
        }
    }
}
