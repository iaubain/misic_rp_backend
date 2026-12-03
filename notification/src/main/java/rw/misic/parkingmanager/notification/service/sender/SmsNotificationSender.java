package rw.misic.parkingmanager.notification.service.sender;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import rw.misic.parkingmanager.integration_util.IntegrationCallResult;
import rw.misic.parkingmanager.integration_util.IntegrationUtil;
import rw.misic.parkingmanager.notification.models.common.NotificationMessage;
import rw.misic.parkingmanager.notification.models.common.NotificationResult;
import rw.misic.parkingmanager.notification.service.loader.NotificationIntegrationTemplatesSeeder;
import rw.misic.parkingmanager.notification_util.NotificationKind;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Delivers SMS envelopes through the integrations module ({@code misic-send-sms} template).
 * Static envelope fields ({@code src}, {@code wait}, {@code contractId}) live on the template;
 * this sender just supplies {@code dest} + {@code message} for the caller's envelope.
 *
 * <p>The call is synchronous so the pipeline can mark the row DELIVERED on the sender return,
 * mirroring the existing email/firebase/kafka senders.
 *
 * <p>Permanent vs transient classification follows {@link IntegrationCallResult#permanent()} —
 * the template's own error mapping is the source of truth, no local heuristics.
 */
public class SmsNotificationSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(SmsNotificationSender.class);

    private final String name;
    private final String templateName;
    private final IntegrationUtil integration;

    public SmsNotificationSender(String name, JsonNode cfg, IntegrationUtil integration) {
        this.name = name;
        this.templateName = pickTemplate(cfg);
        this.integration = integration;
    }

    @Override
    public NotificationKind kind() {
        return NotificationKind.SMS;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public NotificationResult send(NotificationMessage message) {
        if (message.destination() == null || message.destination().isBlank()) {
            return NotificationResult.failPermanent(name, "SMS destination (MSISDN) is required");
        }
        if (message.body() == null || message.body().isBlank()) {
            return NotificationResult.failPermanent(name, "SMS body is required");
        }

        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("dest", message.destination());
        ctx.put("message", message.body());

        IntegrationCallResult result;
        try {
            result = integration.invokeSync(templateName, ctx, correlationId(message));
        } catch (Exception ex) {
            log.warn("[sms:{}] integration call threw: {}", name, ex.getMessage());
            return NotificationResult.fail(name, ex.getMessage());
        }
        if (result == null) {
            return NotificationResult.fail(name, "integration returned null result");
        }
        if (result.success()) {
            log.info("[sms:{}] delivered to {} (attempt={}, upstreamCode={})",
                    name, message.destination(), result.attemptCount(),
                    result.mappedResponse() == null ? "?" : result.mappedResponse().get("upstreamCode"));
            return NotificationResult.ok(name);
        }
        String err = result.errorCode() == null
                ? result.errorMessage()
                : result.errorCode() + ": " + result.errorMessage();
        return result.permanent()
                ? NotificationResult.failPermanent(name, err)
                : NotificationResult.fail(name, err);
    }

    private static String pickTemplate(JsonNode cfg) {
        if (cfg != null && cfg.has("integrationTemplate") && cfg.get("integrationTemplate").isTextual()) {
            String custom = cfg.get("integrationTemplate").asString();
            if (custom != null && !custom.isBlank()) return custom;
        }
        return NotificationIntegrationTemplatesSeeder.TPL_SEND_SMS;
    }

    private static String correlationId(NotificationMessage m) {
        // No message id on the envelope — compose one deterministic enough to trace in the audit log.
        return "sms:" + (m.templateName() == null ? "custom" : m.templateName())
                + ":" + (m.userId() == null ? "anon" : m.userId())
                + ":" + System.nanoTime();
    }
}
