package rw.misic.parkingmanager.notification.service.sender;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import rw.misic.parkingmanager.notification.models.common.NotificationMessage;
import rw.misic.parkingmanager.notification.models.common.NotificationResult;
import rw.misic.parkingmanager.notification_util.NotificationKind;
import tools.jackson.databind.JsonNode;

/**
 * Log-only SMTP sender — v1 does not talk to a real SMTP server. Logs the full envelope
 * (host, from, to, subject, body) to the console and returns success so the pipeline
 * stamps the row DELIVERED. Swap to the {@code JavaMailSender}-backed implementation
 * once credentials are provisioned (configuration JSON already carries the shape).
 */
public class EmailNotificationSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationSender.class);

    private final String name;
    private final String host;
    private final String from;

    public EmailNotificationSender(String name, JsonNode cfg) {
        this.name = name;
        this.host = textOrNull(cfg, "host");
        this.from = textOrNull(cfg, "from");
    }

    @Override
    public NotificationKind kind() {
        return NotificationKind.EMAIL;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public NotificationResult send(NotificationMessage message) {
        log.info("[email:{}] host={} from={} to={} subject='{}' body='{}' payload={}",
                name, host, from, message.destination(), message.subject(), message.body(), message.payload());
        return NotificationResult.ok(name);
    }

    private static String textOrNull(JsonNode cfg, String field) {
        if (cfg == null || !cfg.has(field) || cfg.get(field).isNull()) return null;
        return cfg.get(field).asString();
    }
}
