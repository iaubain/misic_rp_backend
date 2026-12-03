package rw.misic.parkingmanager.integrations.models.database.parking_manager;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;
import tools.jackson.databind.JsonNode;

/**
 * Full HTTP contract for a single upstream endpoint. Owns url + headers + body shape, auth,
 * retry, success criteria, response mapping, redaction — in short, everything the executor
 * needs to make the call. Business modules reference by {@code name} and supply a context map.
 */
@Entity
@Table(
        name = "integration_templates",
        uniqueConstraints = @UniqueConstraint(name = "uk_integration_templates_name", columnNames = "name"),
        indexes = @Index(name = "ix_integration_templates_enabled", columnList = "enabled")
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class IntegrationTemplate extends BaseEntity {

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    /** HTTP method: GET | POST | PUT | PATCH | DELETE. */
    @Column(name = "method", nullable = false, length = 16)
    private String method;

    /** Full URL template including base; e.g. "https://api.mtn.com/v1/requesttopay?ref=${ref}". */
    @Column(name = "url_template", nullable = false, length = 1000)
    private String urlTemplate;

    /** JSON map of header-name → placeholder-bearing value. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "headers")
    private JsonNode headers;

    /** "application/json" | "application/x-www-form-urlencoded" | "text/plain" | …. */
    @Column(name = "body_content_type", length = 120)
    private String bodyContentType;

    /** JSON template (object/array/scalar) with ${…} placeholders. Null = no body. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "body_template")
    private JsonNode bodyTemplate;

    /** Nullable — name of an {@link AuthProvider} to apply. Null = no auth step. */
    @Column(name = "auth_provider_name", length = 120)
    private String authProviderName;

    @Column(name = "timeout_ms", nullable = false)
    private long timeoutMs = 30_000L;

    /**
     * {@code {maxAttempts, initialBackoffMs, backoffMultiplier, maxBackoffMs,
     *        retryableStatusCodes:[502,503,504,408,429], retryOnIoError:true}}.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "retry")
    private JsonNode retry;

    /**
     * {@code {expectedStatus:[200,201,202], bodyConditions:[{path:"$.status",op:"EQ",value:"OK"}]}}.
     * Both axes must pass for the call to be classified as success. Empty = any 2xx is success.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "success_criteria")
    private JsonNode successCriteria;

    /**
     * {@code [{path:"$.errorCode", code:"UPSTREAM_401", message:"Unauthorised", permanent:true}]}.
     * First matching entry wins; otherwise we fall back to HTTP-status classification.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "error_mapping")
    private JsonNode errorMapping;

    /** {@code {outputKey: "$.jsonpath", ...}} — applied to successful response bodies. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_mapping")
    private JsonNode responseMapping;

    /** JSON array of header/body keys to mask before writing to the call log. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "redact_keys")
    private JsonNode redactKeys;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;
}
