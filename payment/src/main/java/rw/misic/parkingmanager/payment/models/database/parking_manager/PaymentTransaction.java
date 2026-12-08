package rw.misic.parkingmanager.payment.models.database.parking_manager;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import rw.misic.parkingmanager.payment.models.common.PaymentKind;
import rw.misic.parkingmanager.payment.models.common.PaymentStatus;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.Date;

/** One row per payment attempt. ID doubles as the integration correlationId. */
@Entity
@Table(
        name = "payment_transactions",
        indexes = {
                @Index(name = "ix_payment_transactions_status_created", columnList = "status, created_date"),
                @Index(name = "ix_payment_transactions_user", columnList = "user_id"),
                @Index(name = "ix_payment_transactions_destination", columnList = "destination_ref"),
                @Index(name = "ix_payment_transactions_next_check", columnList = "status, next_check_status_at"),
                // Dedup lookup — (user_id, method_name, client_reference) — see PaymentInitiator.
                @Index(name = "ix_payment_transactions_dedup",
                        columnList = "user_id, method_name, client_reference")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class PaymentTransaction extends BaseEntity {

    @Column(name = "method_name", nullable = false, length = 120)
    private String methodName;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 32)
    private PaymentKind kind;

    @Column(name = "amount", precision = 18, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", length = 8)
    private String currency;

    @Column(name = "destination_ref", length = 500)
    private String destinationRef;

    @Column(name = "user_id", length = 120)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String userId;

    /**
     * Client-generated id for the payment intent — reused on every retry of the same intent
     * by the mobile. The initiator dedupes on {@code (userId, methodName, clientReference)}
     * so double-taps / network retries don't create a second row or fire a second upstream call.
     */
    @Column(name = "client_reference", length = 120)
    private String clientReference;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private PaymentStatus status;

    @Column(name = "upstream_ref", length = 500)
    private String upstreamRef;

    @Column(name = "error_code", length = 120)
    private String errorCode;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "requested_at", nullable = false)
    private Date requestedAt;

    @Column(name = "responded_at")
    private Date respondedAt;

    /** Rendered context the resolver produced, for forensics. Secrets masked prior to persist.
     *  Internal only — never serialized to API responses. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "request_context")
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private JsonNode requestContext;

    /** Mapped response the {@code response_mapping} produced. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "mapped_response")
    private JsonNode mappedResponse;

    /** Rendered request body actually sent on the wire (JSON string). Internal forensic column —
     *  never serialized to API responses. */
    @Column(name = "raw_request", columnDefinition = "TEXT")
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String rawRequest;

    /** Raw response body received from upstream (callback body replaces this when callback fires).
     *  Internal forensic column — never serialized to API responses. */
    @Column(name = "raw_response", columnDefinition = "TEXT")
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String rawResponse;

    /* ---- Check-status loop ---- */

    /** When the status-check scheduler should next probe this transaction. Null = no pending check. */
    @Column(name = "next_check_status_at")
    private Date nextCheckStatusAt;

    /** Last time we called the check-status template for this txn. */
    @Column(name = "last_check_status_at")
    private Date lastCheckStatusAt;

    /** How many times we've called the check-status template. Compared against the method's maxRetries cap. */
    @Column(name = "check_retry_count", nullable = false)
    private int checkRetryCount;
}

