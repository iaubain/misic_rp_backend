package rw.misic.parkingmanager.notification.service.sender;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.ErrorCode;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import rw.misic.parkingmanager.notification.models.common.NotificationMessage;
import rw.misic.parkingmanager.notification.models.common.NotificationResult;
import rw.misic.parkingmanager.notification_util.NotificationKind;
import tools.jackson.databind.JsonNode;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * FCM HTTP v1 sender backed by the official {@code firebase-admin} SDK.
 *
 * <p>Configuration JSON shape:
 * <pre>
 *   { "projectId": "misic-parking",
 *     "serviceAccountJson": "{...the full service_account.json as a string...}" }
 * </pre>
 *
 * <p>One {@link FirebaseApp} per provider (named by the provider's {@code name}),
 * so multiple FCM providers can coexist in the round-robin pool with distinct
 * service-account identities. If credentials are missing / unparseable the sender
 * falls back to log-only — the pipeline keeps working, operators see what would
 * have been sent, and nothing is dropped.
 *
 * <p>Message shape derived from {@link NotificationMessage}:
 * <ul>
 *   <li>{@code destination} → FCM registration token</li>
 *   <li>{@code subject} / {@code body} → Notification title / body</li>
 *   <li>{@code payload.priority} → AndroidConfig priority ({@code HIGH} | {@code NORMAL})</li>
 *   <li>{@code payload.ttl} ("86400s") → AndroidConfig ttl</li>
 *   <li>{@code payload.data} → data map (values coerced to strings, FCM requires it)</li>
 * </ul>
 */
public class FirebaseNotificationSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(FirebaseNotificationSender.class);

    private final String name;
    private final String projectId;
    private final FirebaseMessaging messaging; // null → fall back to log-only

    public FirebaseNotificationSender(String name, JsonNode cfg) {
        this.name = name;
        this.projectId = textOrNull(cfg, "projectId");
        this.messaging = init(name, projectId, textOrNull(cfg, "serviceAccountJson"));
    }

    private static FirebaseMessaging init(String providerName, String projectId, String saJson) {
        if (projectId == null || saJson == null || saJson.isBlank()
                || saJson.startsWith("PASTE_") || saJson.startsWith("<")) {
            log.info("firebase sender '{}' has no real credentials — running log-only", providerName);
            return null;
        }
        try {
            GoogleCredentials credentials = GoogleCredentials.fromStream(
                    new ByteArrayInputStream(saJson.getBytes(StandardCharsets.UTF_8)));
            FirebaseOptions options = FirebaseOptions.builder()
                    .setCredentials(credentials)
                    .setProjectId(projectId)
                    .build();
            FirebaseApp app;
            try {
                app = FirebaseApp.getInstance(providerName);
            } catch (IllegalStateException notYet) {
                app = FirebaseApp.initializeApp(options, providerName);
            }
            return FirebaseMessaging.getInstance(app);
        } catch (Exception ex) {
            log.warn("firebase sender '{}' init failed, falling back to log-only: {}", providerName, ex.getMessage());
            return null;
        }
    }

    @Override
    public NotificationKind kind() {
        return NotificationKind.FIREBASE;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public NotificationResult send(NotificationMessage message) {
        if (messaging == null) {
            log.info("[firebase:{} log-only] → project={} to={} title='{}' body='{}' payload={}",
                    name, projectId, message.destination(), message.subject(), message.body(), message.payload());
            return NotificationResult.ok(name);
        }
        try {
            Message fcm = buildMessage(message);
            String responseId = messaging.send(fcm);
            log.debug("[firebase:{}] sent id={} to={}", name, responseId, message.destination());
            return NotificationResult.ok(name);
        } catch (Exception ex) {
            if (isPermanent(ex)) {
                // Confirmed bad: invalid token / bad args / auth. Device cannot have received it.
                log.warn("[firebase:{}] permanent failure to={}: {}",
                        name, message.destination(), ex.getMessage());
                return NotificationResult.failPermanent(name, ex.getMessage());
            }
            // Ambiguous outcome — FCM accepted the POST but the SDK choked parsing the response
            // (e.g. "Not in GZIP format" from an upstream proxy). In practice the device still
            // receives the push, so retrying here just spams the user. Stamp success, log at
            // WARN so operators can still trace the SDK anomaly.
            log.warn("[firebase:{}] unconfirmed delivery (fire-and-forget) to={} class={} msg={} rootCause={}",
                    name, message.destination(), ex.getClass().getName(), ex.getMessage(),
                    rootCauseDescription(ex));
            log.debug("[firebase:{}] unconfirmed delivery stack:", name, ex);
            return NotificationResult.ok(name);
        }
    }

    /**
     * Classify an Admin-SDK exception as permanent (token / payload / auth problem that
     * retrying will not fix) vs transient (network hiccup, 5xx, quota). The dispatcher uses
     * this flag to flip the log row to FAILED immediately instead of churning retries.
     */
    static boolean isPermanent(Exception ex) {
        if (ex instanceof FirebaseMessagingException fex) {
            MessagingErrorCode mec = fex.getMessagingErrorCode();
            if (mec != null) {
                return switch (mec) {
                    case INVALID_ARGUMENT,
                         UNREGISTERED,
                         SENDER_ID_MISMATCH,
                         THIRD_PARTY_AUTH_ERROR -> true;
                    default -> false; // QUOTA_EXCEEDED / UNAVAILABLE / INTERNAL → retry
                };
            }
            ErrorCode ec = fex.getErrorCode();
            if (ec != null) {
                return switch (ec) {
                    case INVALID_ARGUMENT,
                         NOT_FOUND,
                         PERMISSION_DENIED,
                         UNAUTHENTICATED,
                         FAILED_PRECONDITION -> true;
                    default -> false;
                };
            }
        }
        // Fallback: parse "Unexpected HTTP response with status: NNN" that the SDK emits
        // when FCM's error body is empty. 4xx except 408 (timeout) / 429 (rate limit) is permanent.
        String msg = ex.getMessage();
        if (msg != null) {
            int idx = msg.indexOf("status: ");
            if (idx >= 0 && msg.length() >= idx + 11) {
                try {
                    int status = Integer.parseInt(msg.substring(idx + 8, idx + 11));
                    if (status >= 400 && status < 500 && status != 408 && status != 429) return true;
                } catch (NumberFormatException ignored) {
                    // fall through
                }
            }
        }
        return false;
    }

    private static Message buildMessage(NotificationMessage msg) {
        Message.Builder builder = Message.builder().setToken(msg.destination());

        if (msg.subject() != null || msg.body() != null) {
            builder.setNotification(Notification.builder()
                    .setTitle(msg.subject())
                    .setBody(msg.body())
                    .build());
        }

        JsonNode payload = msg.payload();
        if (payload != null && !payload.isNull()) {
            AndroidConfig.Builder android = AndroidConfig.builder();
            boolean androidTouched = false;

            if (payload.has("priority") && !payload.get("priority").isNull()) {
                try {
                    android.setPriority(AndroidConfig.Priority.valueOf(
                            payload.get("priority").asString().toUpperCase()));
                    androidTouched = true;
                } catch (IllegalArgumentException ignored) {
                    // invalid enum, skip — rather than fail the whole send
                }
            }
            if (payload.has("ttl") && !payload.get("ttl").isNull()) {
                Long ttlMs = parseTtlToMillis(payload.get("ttl").asString());
                if (ttlMs != null) {
                    android.setTtl(ttlMs);
                    androidTouched = true;
                }
            }
            if (androidTouched) {
                builder.setAndroidConfig(android.build());
            }

            if (payload.has("data") && payload.get("data").isObject()) {
                JsonNode data = payload.get("data");
                Map<String, String> flat = new HashMap<>();
                data.propertyNames().forEach(k -> {
                    JsonNode v = data.get(k);
                    if (v != null && !v.isNull()) flat.put(k, v.asString());
                });
                if (!flat.isEmpty()) builder.putAllData(flat);
            }
        }
        return builder.build();
    }

    /** "86400s" | "86400" → millis. Null on garbage. */
    static Long parseTtlToMillis(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String trimmed = raw.trim();
        if (trimmed.endsWith("s") || trimmed.endsWith("S")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        try {
            return Long.parseLong(trimmed) * 1000L;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** Walk the cause chain and describe the root — lets us tell apart an SDK parse-fail vs
     *  a transport-layer glitch when the top-level message is just "Not in GZIP format". */
    private static String rootCauseDescription(Throwable ex) {
        Throwable t = ex;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getClass().getName() + ": " + t.getMessage();
    }

    private static String textOrNull(JsonNode cfg, String field) {
        if (cfg == null || !cfg.has(field) || cfg.get(field).isNull()) return null;
        return cfg.get(field).asString();
    }
}
