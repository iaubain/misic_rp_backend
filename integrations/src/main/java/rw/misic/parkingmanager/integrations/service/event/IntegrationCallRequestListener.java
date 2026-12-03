package rw.misic.parkingmanager.integrations.service.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.integration_util.IntegrationCallRequest;
import rw.misic.parkingmanager.integration_util.IntegrationCallResult;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.IntegrationTemplate;
import rw.misic.parkingmanager.integrations.repository.read.parking_manager.IntegrationTemplateReadRepository;
import rw.misic.parkingmanager.integrations.service.executor.IntegrationCallExecutor;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEventHandler;
import rw.misic.parkingmanager.utilities.event.DomainEventPublisher;

import java.util.Map;
import java.util.Set;

/**
 * Async entry point: consumes {@code integration.call.requested}, runs the executor, publishes
 * {@code integration.call.result}. Business modules (payment, etc.) listen for the result event
 * filtered by their {@code correlationId}.
 */
@Component
public class IntegrationCallRequestListener implements DomainEventHandler<IntegrationCallRequest> {

    private static final Logger log = LoggerFactory.getLogger(IntegrationCallRequestListener.class);
    private static final String SOURCE = "integrations";
    private static final String RESULT_TYPE = "integration.call.result";

    private final IntegrationTemplateReadRepository templateRepo;
    private final IntegrationCallExecutor executor;
    private final DomainEventPublisher events;

    public IntegrationCallRequestListener(IntegrationTemplateReadRepository templateRepo,
                                          IntegrationCallExecutor executor,
                                          DomainEventPublisher events) {
        this.templateRepo = templateRepo;
        this.executor = executor;
        this.events = events;
    }

    @Override
    public Set<String> acceptedTypes() { return Set.of("integration.call.requested"); }

    @Override
    public Class<IntegrationCallRequest> payloadType() { return IntegrationCallRequest.class; }

    @Override
    public void handle(DomainEvent<IntegrationCallRequest> event) {
        IntegrationCallRequest req = event.data();
        if (req == null) {
            log.warn("integration.call.requested with null payload — ignoring");
            return;
        }
        IntegrationTemplate template = templateRepo.findByName(req.templateName()).orElse(null);
        if (template == null || !template.isEnabled()) {
            log.warn("async invoke: template '{}' missing or disabled", req.templateName());
            events.publish(DomainEvent.of(RESULT_TYPE, SOURCE, req.correlationId(),
                    new IntegrationCallResult(req.correlationId(), req.templateName(), false, true, 0, Map.of(),
                            null, null, Map.of(), 0, 0, "TEMPLATE_UNAVAILABLE",
                            "integration template '" + req.templateName() + "' missing or disabled")));
            return;
        }
        IntegrationCallResult result = executor.execute(template, req.context(), req.correlationId());
        events.publish(DomainEvent.of(RESULT_TYPE, SOURCE, req.correlationId(), result));
    }
}
