package rw.misic.parkingmanager.integrations.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.integration_util.IntegrationCallRequest;
import rw.misic.parkingmanager.integration_util.IntegrationCallResult;
import rw.misic.parkingmanager.integration_util.IntegrationUtil;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.IntegrationTemplate;
import rw.misic.parkingmanager.integrations.repository.read.parking_manager.IntegrationTemplateReadRepository;
import rw.misic.parkingmanager.integrations.service.executor.IntegrationCallExecutor;
import rw.misic.parkingmanager.utilities.event.DomainEvent;
import rw.misic.parkingmanager.utilities.event.DomainEventPublisher;

import java.util.Map;

/**
 * Public implementation of {@link IntegrationUtil}. Sync path goes directly to the executor;
 * async path fires an {@code integration.call.requested} event — a module-local listener
 * (below) consumes it, runs the executor, and emits {@code integration.call.result}.
 */
@Service
public class IntegrationUtilImpl implements IntegrationUtil {

    private static final Logger log = LoggerFactory.getLogger(IntegrationUtilImpl.class);
    private static final String SOURCE = "integrations";

    private final IntegrationTemplateReadRepository templateRepo;
    private final IntegrationCallExecutor executor;
    private final DomainEventPublisher events;

    public IntegrationUtilImpl(IntegrationTemplateReadRepository templateRepo,
                               IntegrationCallExecutor executor,
                               DomainEventPublisher events) {
        this.templateRepo = templateRepo;
        this.executor = executor;
        this.events = events;
    }

    @Override
    public void invokeAsync(String templateName, Map<String, Object> context, String correlationId) {
        events.publish(DomainEvent.of(
                "integration.call.requested",
                SOURCE,
                correlationId,
                new IntegrationCallRequest(templateName, context, correlationId, IntegrationCallRequest.Mode.ASYNC)));
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public IntegrationCallResult invokeSync(String templateName, Map<String, Object> context, String correlationId) {
        IntegrationTemplate template = templateRepo.findByName(templateName).orElse(null);
        if (template == null || !template.isEnabled()) {
            log.warn("sync invoke: template '{}' missing or disabled", templateName);
            return new IntegrationCallResult(correlationId, templateName, false, true, 0, Map.of(), null, null,
                    Map.of(), 0, 0, "TEMPLATE_UNAVAILABLE",
                    "integration template '" + templateName + "' missing or disabled");
        }
        return executor.execute(template, context, correlationId);
    }
}
