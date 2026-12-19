package rw.misic.parkingmanager.marketplace.models.database.parking_manager;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;

import java.util.Date;

/**
 * One row per published build of a mobile app in a given country. The checkUpdate resolver
 * picks the highest {@code versionCode} among enabled rows for the request's
 * {@code (appName, packageName, countryCode)} and compares with the client's current version.
 *
 * <p>{@code forceUpdate} on a row means "any client below this version must upgrade"; set it on
 * a release that contains a security fix or a breaking server change. {@code minSupportedVersionCode}
 * is an optional hard floor — strictly below it, force-update regardless of the per-row flag.
 */
@Entity
@Table(
        name = "app_releases",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_app_releases_identity",
                columnNames = {"app_name", "country_code", "package_name", "version_code"}
        ),
        indexes = {
                @Index(name = "ix_app_releases_lookup",
                        columnList = "app_name, package_name, country_code, enabled, version_code"),
                @Index(name = "ix_app_releases_released_at", columnList = "enabled, released_at")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class AppRelease extends BaseEntity {

    @Column(name = "app_name", nullable = false, length = 120)
    private String appName;

    @Column(name = "package_name", nullable = false, length = 200)
    private String packageName;

    @Column(name = "country_code", nullable = false, length = 8)
    private String countryCode;

    @Column(name = "version_code", nullable = false)
    private int versionCode;

    @Column(name = "version_name", length = 60)
    private String versionName;

    @Column(name = "download_url", nullable = false, length = 500)
    private String downloadUrl;

    @Column(name = "force_update", nullable = false)
    private boolean forceUpdate = false;

    /** Optional hard floor — clients strictly below this versionCode are force-upgraded
     *  regardless of per-row {@code forceUpdate}. Lets ops set a single number on the latest
     *  release to block the long tail without tagging every intermediate row. */
    @Column(name = "min_supported_version_code")
    private Integer minSupportedVersionCode;

    @Column(name = "release_notes", length = 2000)
    private String releaseNotes;

    @Column(name = "released_at", nullable = false)
    private Date releasedAt;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    /**
     * Optional pin — this release's "help / support" content. When set, the mobile should
     * prefer this over the {@code GET /application/support/by-app/{appId}} fallback. Scalar
     * reference (no JPA relation) to keep the response envelope simple and avoid cross-entity
     * lazy-loading surprises.
     */
    @Column(name = "support_id", length = 120)
    private String supportId;
}
