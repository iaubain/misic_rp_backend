package rw.misic.parkingmanager.integrations.service.executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import rw.misic.parkingmanager.integration_util.IntegrationCallResult;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.IntegrationCallLog;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.IntegrationTemplate;
import rw.misic.parkingmanager.integrations.repository.write.parking_manager.IntegrationCallLogWriteRepository;
import rw.misic.parkingmanager.integrations.service.auth.AuthApplier;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import tools.jackson.databind.JsonNode;

import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Actually does the call: render URL + headers + body, apply auth, POST/GET/… with retry,
 * classify success + error, extract response mapping, persist a (redacted) audit log row.
 *
 * <p>No events here — that's the listener's job. This class is called directly by
 * {@code IntegrationUtilImpl.invokeSync} and by the async listener.
 */
@Component
public class IntegrationCallExecutor {

    private static final Logger log = LoggerFactory.getLogger(IntegrationCallExecutor.class);
    private static final String REDACTED = "[REDACTED]";

    private final HttpClientFactory clientFactory;
    private final AuthApplier authApplier;
    private final IntegrationCallLogWriteRepository logRepo;

    public IntegrationCallExecutor(HttpClientFactory clientFactory, AuthApplier authApplier,
                                   IntegrationCallLogWriteRepository logRepo) {
        this.clientFactory = clientFactory;
        this.authApplier = authApplier;
        this.logRepo = logRepo;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    public IntegrationCallResult execute(IntegrationTemplate template, Map<String, Object> context, String correlationId) {
        Date startedAt = new Date();
        long startNanos = System.nanoTime();

        // Render request parts
        String url = TemplateRenderer.renderString(template.getUrlTemplate(), context);
        Map<String, String> headers = new LinkedHashMap<>();
        if (template.getHeaders() != null && template.getHeaders().isObject()) {
            template.getHeaders().propertyNames().forEach(h -> headers.put(h,
                    TemplateRenderer.renderString(template.getHeaders().get(h).asString(), context)));
        }
        Map<String, String> authHeaders = authApplier.apply(template.getAuthProviderName());
        authHeaders.forEach(headers::putIfAbsent);

        String bodyString = null;
        JsonNode bodyRendered = TemplateRenderer.renderJson(template.getBodyTemplate(), context);
        if (bodyRendered != null && !bodyRendered.isNull() && !bodyRendered.isMissingNode()) {
            // For non-JSON content types with a textual payload, send the raw string without
            // JSON quoting — otherwise a plate "RAK433N" would go on the wire as "\"RAK433N\"".
            String ct = template.getBodyContentType();
            boolean rawText = bodyRendered.isTextual() && ct != null
                    && (ct.startsWith("text/") || ct.equals("*/*")
                            || ct.startsWith("application/x-www-form-urlencoded"));
            bodyString = rawText ? bodyRendered.asString() : UtilSerializer.toJsonString(bodyRendered);
        }

        RetryPolicy retry = RetryPolicy.fromJson(template.getRetry());
        Set<String> redactKeys = parseRedactKeys(template.getRedactKeys());

        int attempt = 0;
        int statusCode = 0;
        JsonNode responseBodyJson = null;
        String rawResponseBody = null;
        Map<String, String> responseHeaders = Map.of();
        String errorMessageRaw = null;

        RestClient client = clientFactory.build(template.getTimeoutMs());
        while (attempt < retry.maxAttempts()) {
            attempt++;
            try {
                ResponseEntity<String> resp = invoke(client, template.getMethod(), url, headers, bodyString,
                        template.getBodyContentType());
                statusCode = resp.getStatusCode().value();
                rawResponseBody = resp.getBody();
                responseBodyJson = parseJsonSafe(rawResponseBody);
                responseHeaders = flattenHeaders(resp.getHeaders());
                errorMessageRaw = null;

                boolean willRetry = retry.retryableStatusCodes().contains(statusCode) && attempt < retry.maxAttempts();
                if (!willRetry) break;
                sleep(retry.backoff(attempt - 1));
            } catch (RestClientResponseException httpErr) {
                statusCode = httpErr.getStatusCode().value();
                rawResponseBody = httpErr.getResponseBodyAsString();
                responseBodyJson = parseJsonSafe(rawResponseBody);
                errorMessageRaw = httpErr.getMessage();
                boolean willRetry = retry.retryableStatusCodes().contains(statusCode) && attempt < retry.maxAttempts();
                if (!willRetry) break;
                sleep(retry.backoff(attempt - 1));
            } catch (Exception ioOrOther) {
                statusCode = 0;
                rawResponseBody = null;
                responseBodyJson = null;
                errorMessageRaw = ioOrOther.getMessage();
                boolean willRetry = retry.retryOnIoError() && attempt < retry.maxAttempts();
                if (!willRetry) break;
                sleep(retry.backoff(attempt - 1));
            }
        }

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;

        boolean success = SuccessClassifier.isSuccess(statusCode, responseBodyJson, template.getSuccessCriteria());
        Map<String, Object> mapped = success
                ? ResponseMapper.apply(responseBodyJson, template.getResponseMapping())
                : Map.of();

        String errorCode = null;
        String errorMessage = null;
        boolean permanent = false;
        if (!success) {
            ErrorMapper.Mapped m = ErrorMapper.map(statusCode, responseBodyJson, template.getErrorMapping(),
                    errorMessageRaw);
            errorCode = m.code();
            errorMessage = m.message();
            permanent = m.permanent();
        }

        persistAudit(template, correlationId, url, headers, bodyString, statusCode, responseHeaders,
                rawResponseBody, success, permanent, errorCode, errorMessage, attempt, elapsedMs,
                startedAt, redactKeys);

        return new IntegrationCallResult(correlationId, template.getName(), success, permanent, statusCode,
                responseHeaders, bodyString, rawResponseBody, mapped, attempt, elapsedMs, errorCode, errorMessage);
    }

    private ResponseEntity<String> invoke(RestClient client, String method, String url,
                                          Map<String, String> headers, String body, String contentType) {
        HttpMethod m = HttpMethod.valueOf(method.toUpperCase());
        RestClient.RequestBodySpec spec = client.method(m).uri(url);
        headers.forEach(spec::header);
        if (body != null) {
            if (contentType != null && !contentType.isBlank()) {
                spec.contentType(MediaType.parseMediaType(contentType));
            } else {
                spec.contentType(MediaType.APPLICATION_JSON);
            }
            spec.body(body);
        }
        return spec.retrieve().toEntity(String.class);
    }

    private static JsonNode parseJsonSafe(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try { return UtilSerializer.toJsonNode(UtilSerializer.fromJsonString(raw, Object.class)); }
        catch (Exception ex) { return null; }
    }

    private static Map<String, String> flattenHeaders(HttpHeaders h) {
        Map<String, String> out = new LinkedHashMap<>();
        if (h == null) return out;
        h.forEach((k, vs) -> out.put(k, vs != null && !vs.isEmpty() ? vs.get(0) : ""));
        return out;
    }

    private static Set<String> parseRedactKeys(JsonNode node) {
        Set<String> out = new HashSet<>();
        if (node == null || !node.isArray()) return out;
        for (int i = 0; i < node.size(); i++) if (node.get(i).isTextual()) out.add(node.get(i).asString());
        return out;
    }

    private static void sleep(long ms) {
        try { if (ms > 0) Thread.sleep(ms); }
        catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
    }

    private void persistAudit(IntegrationTemplate t, String correlationId, String url,
                              Map<String, String> headers, String body, int statusCode,
                              Map<String, String> responseHeaders, String responseBody, boolean success,
                              boolean permanent, String errorCode, String errorMessage,
                              int attempt, long elapsedMs, Date startedAt, Set<String> redactKeys) {
        try {
            IntegrationCallLog row = new IntegrationCallLog();
            row.setTemplateName(t.getName());
            row.setCorrelationId(correlationId);
            row.setMethod(t.getMethod());
            row.setUrl(url);
            row.setRequestHeaders(UtilSerializer.toJsonNode(redactMap(headers, redactKeys)));
            row.setRequestBody(truncate(redactBody(body, redactKeys), 8000));
            row.setStatusCode(statusCode == 0 ? null : statusCode);
            row.setResponseHeaders(UtilSerializer.toJsonNode(redactMap(responseHeaders, redactKeys)));
            row.setResponseBody(truncate(responseBody, 8000));
            row.setSuccess(success);
            row.setPermanentFailure(!success ? permanent : null);
            row.setErrorCode(errorCode);
            row.setErrorMessage(truncate(errorMessage, 1000));
            row.setAttemptCount(attempt);
            row.setElapsedMs(elapsedMs);
            row.setStartedAt(startedAt);
            logRepo.save(row);
        } catch (Exception ex) {
            log.warn("failed to persist integration call log for template={} corr={}: {}",
                    t.getName(), correlationId, ex.getMessage());
        }
    }

    private static Map<String, String> redactMap(Map<String, String> src, Set<String> redactKeys) {
        if (src == null || src.isEmpty()) return Map.of();
        Map<String, String> out = new LinkedHashMap<>();
        src.forEach((k, v) -> {
            boolean redact = redactKeys.stream().anyMatch(rk -> rk.equalsIgnoreCase(k));
            out.put(k, redact ? REDACTED : v);
        });
        return out;
    }

    private static String redactBody(String body, Set<String> redactKeys) {
        if (body == null || body.isBlank() || redactKeys.isEmpty()) return body;
        String out = body;
        for (String k : redactKeys) {
            // best-effort: redact the value of any "k":"…" pair in JSON
            out = out.replaceAll("(\"" + java.util.regex.Pattern.quote(k) + "\"\\s*:\\s*\")[^\"]*\"",
                    "$1" + REDACTED + "\"");
        }
        return out;
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** No-op accessor kept for callers that want to pre-materialize the list. */
    public List<String> noop() { return List.of(); }
}
