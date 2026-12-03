package rw.misic.parkingmanager.integrations.models.database.parking_manager;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;
import tools.jackson.databind.JsonNode;

import java.util.Date;

/** One row per executor call attempt summary. Secrets masked per template.redactKeys. */
@Entity
@Table(
        name = "integration_call_logs",
        indexes = {
                @Index(name = "ix_integration_call_logs_correlation", columnList = "correlation_id"),
                @Index(name = "ix_integration_call_logs_template", columnList = "template_name"),
                @Index(name = "ix_integration_call_logs_created", columnList = "created_date")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class IntegrationCallLog extends BaseEntity {

    @Column(name = "template_name", nullable = false, length = 120)
    private String templateName;

    @Column(name = "correlation_id", length = 120)
    private String correlationId;

    @Column(name = "method", nullable = false, length = 16)
    private String method;

    @Column(name = "url", nullable = false, length = 1000)
    private String url;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "request_headers")
    private JsonNode requestHeaders;

    @Column(name = "request_body", columnDefinition = "TEXT")
    private String requestBody;

    @Column(name = "status_code")
    private Integer statusCode;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_headers")
    private JsonNode responseHeaders;

    @Column(name = "response_body", columnDefinition = "TEXT")
    private String responseBody;

    @Column(name = "success", nullable = false)
    private boolean success;

    @Column(name = "permanent_failure")
    private Boolean permanentFailure;

    @Column(name = "error_code", length = 120)
    private String errorCode;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "elapsed_ms", nullable = false)
    private long elapsedMs;

    @Column(name = "started_at")
    private Date startedAt;
}
