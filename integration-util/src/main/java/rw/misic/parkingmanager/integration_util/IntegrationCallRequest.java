package rw.misic.parkingmanager.integration_util;

import java.util.Map;

/**
 * Payload of {@code DomainEvent<IntegrationCallRequest>} (type = {@code integration.call.requested}).
 *
 * <p>Business modules publish this with a {@code templateName} + a resolved {@code context} map.
 * Integration module looks up the named {@code IntegrationTemplate}, renders URL + headers + body
 * against the context, executes with the template's retry + auth + success criteria, and emits a
 * {@link IntegrationCallResult} back on the bus (keyed by {@code correlationId}).
 *
 * <p>{@code mode=SYNC} is used only for the direct {@code IntegrationUtil.invokeSync} path (no
 * event fired); the async path always flows through {@code DomainEvent}.
 */
public record IntegrationCallRequest(
        String templateName,
        Map<String, Object> context,
        String correlationId,
        Mode   mode
) {
    public enum Mode { ASYNC, SYNC }
}
