package rw.misic.parkingmanager.payment.models.database.parking_manager;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import rw.misic.parkingmanager.payment.models.common.PaymentKind;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;
import tools.jackson.databind.JsonNode;

/**
 * One row per business variant of a payment option (e.g. {@code CASH_FIELD}, {@code MTN_MOMO},
 * {@code AIRTEL_MOMO}). References an {@link rw.misic.parkingmanager.integrations.models.database.parking_manager.IntegrationTemplate}
 * by name for the HTTP contract; owns the form shape + mapping on this side.
 */
@Entity
@Table(
        name = "payment_methods",
        uniqueConstraints = @UniqueConstraint(name = "uk_payment_methods_name", columnNames = "name"),
        indexes = @Index(name = "ix_payment_methods_kind_enabled", columnList = "kind, enabled")
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class PaymentMethod extends BaseEntity {

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 32)
    private PaymentKind kind;

    /** Name of the integration template this method calls (nullable for CASH / internal-only methods). */
    @Column(name = "integration_template", length = 120)
    private String integrationTemplate;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "priority")
    private Integer priority;

    /**
     * JSON array of {@code FormField}. One entry per placeholder the integration template needs,
     * plus any form field the frontend should render (visible), plus hidden server-populated
     * fields (TOKEN/STATIC/AUTO).
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "form_config", nullable = false)
    private JsonNode formConfig;

    /**
     * Optional JSON-path dictionary applied to the response body after a successful call.
     * Example: {@code {"upstreamRef":"$.paymentRef","statusHint":"$.REQUESTSTATUS"}}. Null means
     * "store rawResponseBody; no extracted values".
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_mapping")
    private JsonNode responseMapping;
}
