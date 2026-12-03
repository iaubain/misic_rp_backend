package rw.misic.parkingmanager.integration_util;

import java.util.Map;

/**
 * Payload of {@code DomainEvent<IntegrationCallResult>} (type = {@code integration.call.result}).
 *
 * <p>{@code success} is derived from the template's success criteria — HTTP status in the
 * {@code expectedStatus} set AND every {@code successBodyCondition} JSONPath predicate matches.
 * A 200 with a wrong body-condition flips to {@code success=false}.
 *
 * <p>{@code mappedResponse} is the result of running the template's {@code responseMapping} JSONPath
 * dictionary over the raw body — consumers that declared one get a ready-to-store map; others can
 * fall back to {@code rawBody}.
 */
public record IntegrationCallResult(
        String  correlationId,
        String  templateName,
        boolean success,
        boolean permanent,                 // true → terminal failure; retries won't help
        int     statusCode,                // 0 when the call never landed (IOException, etc.)
        Map<String, String> responseHeaders,
        String  requestBody,               // rendered body actually sent on the wire (redacted mirror lives in the log)
        String  responseBody,              // raw, for consumers that want the whole thing
        Map<String, Object> mappedResponse,// template.responseMapping applied, null if none
        int     attemptCount,
        long    elapsedMs,
        String  errorCode,                 // template-declared error mapping or sender's classification
        String  errorMessage               // null on success
) {
}
