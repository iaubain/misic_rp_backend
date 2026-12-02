package rw.misic.parkingmanager.notification.service.sender;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import rw.misic.parkingmanager.notification.models.common.NotificationMessage;
import rw.misic.parkingmanager.notification.models.common.NotificationResult;
import rw.misic.parkingmanager.notification_util.NotificationKind;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import tools.jackson.databind.JsonNode;

/**
 * Log-only Kafka sender — v1 does not produce to a real broker. Logs the full envelope
 * (bootstrap servers, topic, key, serialised body) to the console. Swap to a real
 * {@code KafkaTemplate}-backed implementation once a broker is reachable; the
 * configuration JSON shape already matches.
 */
public class KafkaNotificationSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(KafkaNotificationSender.class);

    private final String name;
    private final String bootstrapServers;
    private final String topic;

    public KafkaNotificationSender(String name, JsonNode cfg) {
        this.name = name;
        this.bootstrapServers = textOr(cfg, "bootstrapServers", "localhost:9092");
        this.topic = textOr(cfg, "topic", "parking-notifications");
    }

    @Override
    public NotificationKind kind() {
        return NotificationKind.KAFKA;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public NotificationResult send(NotificationMessage message) {
        String json = UtilSerializer.toJsonString(message);
        log.info("[kafka:{}] bootstrap={} topic={} key={} value={}",
                name, bootstrapServers, topic, message.destination(), json);
        return NotificationResult.ok(name);
    }

    private static String textOr(JsonNode cfg, String field, String fallback) {
        if (cfg == null || !cfg.has(field) || cfg.get(field).isNull()) return fallback;
        return cfg.get(field).asString();
    }
}
