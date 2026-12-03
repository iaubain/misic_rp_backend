package rw.misic.parkingmanager.payment.models.database.parking_manager;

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
                @Index(name = "ix_payment_transactions_destination", columnList = "destination_ref")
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
    private String userId;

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

    /** Rendered context the resolver produced, for forensics. Secrets masked prior to persist. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "request_context")
    private JsonNode requestContext;

    /** Mapped response the {@code response_mapping} produced. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "mapped_response")
    private JsonNode mappedResponse;
}
