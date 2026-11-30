package rw.misic.parkingmanager.operations.models.database.parking_manager;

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
 * Country-scoped plate-pattern catalog entry. One row per country: patterns is a
 * JSON array of Java-flavor regex strings (OR-joined at compile time by the client).
 *
 * <p>Mobile clients fetch the full catalog as {@code {version, fetchedAt, countries:[…]}}
 * for off-line validation at park-in. Backend management is through the generic CRUD
 * controller; the public mobile endpoint can be added later as a thin read-only view.
 */
@Entity
@Table(
        name = "plate_patterns",
        uniqueConstraints = @UniqueConstraint(name = "uk_plate_patterns_country_code", columnNames = "country_code"),
        indexes = @Index(name = "ix_plate_patterns_sort_order", columnList = "sort_order")
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class PlatePattern extends BaseEntity {

    @Column(name = "country", nullable = false, length = 120)
    private String country;

    @Column(name = "country_code", nullable = false, length = 8)
    private String countryCode;

    @Column(name = "flag_local", length = 64)
    private String flagLocal;

    @Column(name = "flag_url", length = 500)
    private String flagUrl;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "patterns")
    private JsonNode patterns;

    @Column(name = "sort_order")
    private Integer sortOrder;
}
