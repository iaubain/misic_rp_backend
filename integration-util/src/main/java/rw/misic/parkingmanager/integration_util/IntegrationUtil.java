package rw.misic.parkingmanager.integration_util;

import java.util.Map;

/**
 * Cross-module entry point to the integration pipeline. Implemented in {@code integrations}
 * module; callers depend only on this interface + the DTOs so they never link against
 * integration internals.
 */
public interface IntegrationUtil {

    /**
     * Fire-and-forget. Returns immediately; a {@code DomainEvent<IntegrationCallResult>}
     * lands on the bus later. Consumers filter on {@code correlationId} to match up.
     */
    void invokeAsync(String templateName, Map<String, Object> context, String correlationId);

    /**
     * Synchronous. Blocks up to the template's {@code timeoutMs} (retry still applies).
     * Does NOT publish a result event — caller gets the outcome directly. Use when the
     * HTTP response must inform the current request (e.g. OTP initiation UX).
     */
    IntegrationCallResult invokeSync(String templateName, Map<String, Object> context, String correlationId);
}
