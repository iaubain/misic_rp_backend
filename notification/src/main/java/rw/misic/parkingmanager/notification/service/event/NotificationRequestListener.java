package rw.misic.parkingmanager.notification.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.notification.config.NotificationProperties;
import rw.misic.parkingmanager.notification.models.common.NotificationStatus;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationMessageLog;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationTemplate;
import rw.misic.parkingmanager.notification.repository.read.parking_manager.NotificationTemplateReadRepository;
import rw.misic.parkingmanager.notification.repository.write.parking_manager.NotificationMessageLogWriteRepository;
import rw.misic.parkingmanager.notification.service.common.NotificationDispatcher;
import rw.misic.parkingmanager.notification_util.NotificationKind;
import rw.misic.parkingmanager.notification_util.NotificationRequest;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEventHandler;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Consumes {@code DomainEvent<NotificationRequest>} events. Accepts the configured list of
 * type patterns ({@code notification.listener.types}); default {@code notification.*}.
 * Resolves the template (or handles 'template-custom' inline), renders placeholders, fans
 * out one PENDING row per kind, and hands each row to the dispatcher. Fire-and-forget.
 */
@Component
public class NotificationRequestListener implements DomainEventHandler<NotificationRequest> {

    private static final Logger log = LoggerFactory.getLogger(NotificationRequestListener.class);

    private final NotificationTemplateReadRepository templateRepo;
    private final NotificationMessageLogWriteRepository writeRepo;
    private final NotificationDispatcher dispatcher;
    private final NotificationProperties props;

    public NotificationRequestListener(
            NotificationTemplateReadRepository templateRepo,
            NotificationMessageLogWriteRepository writeRepo,
            NotificationDispatcher dispatcher,
            NotificationProperties props
    ) {
        this.templateRepo = templateRepo;
        this.writeRepo = writeRepo;
        this.dispatcher = dispatcher;
        this.props = props;
    }

    @Override
    public Set<String> acceptedTypes() {
        List<String> types = props.getListener().getTypes();
        return types == null || types.isEmpty() ? Set.of("notification.*") : new LinkedHashSet<>(types);
    }

    @Override
    public Class<NotificationRequest> payloadType() {
        return NotificationRequest.class;
    }

    @Override
    public void handle(DomainEvent<NotificationRequest> event) {
        if (event.data() == null) {
            log.warn("{} fired with null NotificationRequest — dropping", event.type());
            return;
        }
        try {
            List<NotificationMessageLog> rows = persistFanOut(event.data());
            for (NotificationMessageLog row : rows) {
                dispatcher.deliver(row);
            }
        } catch (Exception ex) {
            log.error("failed to handle notification event type={} dest={}: {}",
                    event.type(), event.data().destination(), ex.getMessage(), ex);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    protected List<NotificationMessageLog> persistFanOut(NotificationRequest request) {
        String subject;
        String body;
        List<NotificationKind> kinds;
        JsonNode renderedMetadata = null;

        if (request.isCustom()) {
            subject = request.customSubject();
            body = request.customBody();
            kinds = request.customKinds() != null ? new ArrayList<>(request.customKinds()) : List.of();
            if (kinds.isEmpty()) {
                log.warn("custom notification for user={} dropped — no customKinds", request.userId());
                return List.of();
            }
        } else {
            Optional<NotificationTemplate> maybe = templateRepo.findByName(request.templateName());
            if (maybe.isEmpty()) {
                log.warn("template '{}' not found — dropping event for user={}",
                        request.templateName(), request.userId());
                return List.of();
            }
            NotificationTemplate t = maybe.get();
            if (!t.isEnabled()) {
                log.warn("template '{}' is disabled — dropping event for user={}",
                        request.templateName(), request.userId());
                return List.of();
            }
            subject = render(t.getSubject(), request.templateValues());
            body = render(t.getBody(), request.templateValues());
            kinds = parseKinds(t.getKinds());
            renderedMetadata = renderMetadata(t.getMetadata(), request.templateValues());
        }

        // De-dupe kinds — two FIREBASE in the template array should not fan out to two rows.
        List<NotificationMessageLog> rows = new ArrayList<>(kinds.size());
        Set<NotificationKind> seen = new HashSet<>();
        for (NotificationKind kind : kinds) {
            if (!seen.add(kind)) continue;
            NotificationMessageLog row = new NotificationMessageLog();
            row.setTemplateName(request.templateName());
            row.setKind(kind);
            row.setDestination(request.destination());
            row.setUserId(request.userId());
            row.setSubject(subject);
            row.setBody(body);
            row.setPayload(renderedMetadata);
            row.setStatus(NotificationStatus.PENDING);
            row.setAttemptCount(0);
            rows.add(writeRepo.save(row));
        }
        return rows;
    }

    static JsonNode renderMetadata(JsonNode node, Map<String, String> values) {
        if (node == null || node.isMissingNode() || node.isNull()) return node;
        if (values == null || values.isEmpty()) return node;
        return UtilSerializer.toJsonNode(renderDeep(node, values));
    }

    private static Object renderDeep(JsonNode node, Map<String, String> values) {
        if (node.isObject()) {
            Map<String, Object> out = new java.util.LinkedHashMap<>();
            node.propertyNames().forEach(field -> out.put(field, renderDeep(node.get(field), values)));
            return out;
        }
        if (node.isArray()) {
            List<Object> out = new ArrayList<>(node.size());
            for (int i = 0; i < node.size(); i++) out.add(renderDeep(node.get(i), values));
            return out;
        }
        if (node.isTextual()) return render(node.asString(), values);
        if (node.isBoolean()) return node.asBoolean();
        if (node.isIntegralNumber()) return node.asLong();
        if (node.isFloatingPointNumber()) return node.asDouble();
        return null;
    }

    static String render(String tpl, Map<String, String> values) {
        if (tpl == null || tpl.isEmpty() || values == null || values.isEmpty()) return tpl;
        String out = tpl;
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (e.getKey() == null) continue;
            out = out.replace("${" + e.getKey() + "}", e.getValue() != null ? e.getValue() : "");
        }
        return out;
    }

    static List<NotificationKind> parseKinds(JsonNode node) {
        if (node == null || !node.isArray()) return List.of();
        List<NotificationKind> out = new ArrayList<>();
        for (int i = 0; i < node.size(); i++) {
            JsonNode v = node.get(i);
            if (v == null || v.isNull()) continue;
            try {
                out.add(NotificationKind.valueOf(v.asString().toUpperCase()));
            } catch (IllegalArgumentException ignored) {
                // skip garbage entries — the template stays usable for its valid kinds
            }
        }
        return out;
    }
}
