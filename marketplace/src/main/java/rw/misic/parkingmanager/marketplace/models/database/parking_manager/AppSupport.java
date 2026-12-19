package rw.misic.parkingmanager.marketplace.models.database.parking_manager;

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

/**
 * One rich-text "help / support" blob per app (identified by {@code app_id}, e.g.
 * {@code MISIC_CONDUCTOR}). The content field is a JSON structure the mobile renders with a
 * type-dispatch loop — new block types can be introduced upstream and the mobile just skips
 * unknown ones until it ships support for them.
 *
 * <p>Multiple rows per {@code app_id} are allowed — the {@code by-app} lookup picks the newest
 * enabled row. Operators update by publishing a new row + disabling the old one (or
 * soft-deleting). An {@link AppRelease} may optionally FK to a specific row via
 * {@code support_id} to pin support content to a release.
 */
@Entity
@Table(
        name = "app_support",
        indexes = {
                @Index(name = "ix_app_support_app_id", columnList = "app_id, enabled, created_date"),
                @Index(name = "ix_app_support_enabled", columnList = "enabled")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class AppSupport extends BaseEntity {

    /** Ops-friendly label — e.g. "misic-conductor-2026-H2". Not a business key. */
    @Column(name = "name", nullable = false, length = 200)
    private String name;

    /** Business key — the app this support content is written for ({@code MISIC_CONDUCTOR}, etc).
     *  Matches {@link AppRelease#getAppName()}. */
    @Column(name = "app_id", nullable = false, length = 120)
    private String appId;

    /**
     * Rendering-schema version. Mobile dispatches on this before parsing the content — if a
     * client ships only v1 support and the server returns v2, the client should either show
     * the plain-text fallback or prompt an upgrade. Default 1.
     */
    @Column(name = "content_version", nullable = false)
    private int contentVersion = 1;

    /**
     * Free-form JSON payload. Shape documented in {@code MOBILE_INTEGRATION.md §12.9} — the
     * canonical {@code {type: "rich_text", version, content: [{type, value, display?}, ...]}}
     * envelope. We store whatever ops publishes; the mobile dispatches on {@code content[*].type}.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "content", nullable = false)
    private JsonNode content;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    /**
     * Display order when ops has multiple enabled support rows for the same app. Lower values
     * come first (ascending). Single-row endpoints ({@code /by-app}, {@code /resolve}) pick the
     * lowest ordering among enabled rows, breaking ties by newest {@code created_date}. Default
     * 0 so pre-existing rows don't need a backfill — they tie on ordering and fall back to the
     * creation-date sort, matching the previous "newest enabled" behaviour.
     */
    @Column(name = "ordering", nullable = false)
    private int ordering = 0;
}
