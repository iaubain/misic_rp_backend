package rw.misic.parkingmanager.marketplace.models.database.parking_manager;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;

import java.util.Date;

/**
 * Audit trail of every {@code checkUpdate} hit. Fire-and-forget write, no FK to {@link AppRelease}
 * so re-publishing or deleting a release never breaks historical rows. Useful for upgrade-rollout
 * analytics (what versions are still in the wild? how fast are devices moving to the new build?).
 *
 * <p>Env-gated by {@code marketplace.check-log.enabled} so we can turn off writes if volume gets
 * noisy. Keep it on by default — the row is tiny and the signal is operationally valuable.
 */
@Entity
@Table(
        name = "app_check_logs",
        indexes = {
                @Index(name = "ix_app_check_logs_app_time",
                        columnList = "app_name, country_code, checked_at"),
                @Index(name = "ix_app_check_logs_device",
                        columnList = "device_serial_number, checked_at")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class AppCheckLog extends BaseEntity {

    @Column(name = "device_serial_number", length = 120)
    private String deviceSerialNumber;

    @Column(name = "app_name", nullable = false, length = 120)
    private String appName;

    @Column(name = "package_name", nullable = false, length = 200)
    private String packageName;

    @Column(name = "country_code", nullable = false, length = 8)
    private String countryCode;

    @Column(name = "client_version_code", nullable = false)
    private int clientVersionCode;

    @Column(name = "client_version_name", length = 60)
    private String clientVersionName;

    /** The version we told the client is the latest. Equals {@code clientVersionCode} when we had
     *  no release on file (no row to recommend). */
    @Column(name = "recommended_version_code", nullable = false)
    private int recommendedVersionCode;

    @Column(name = "is_behind", nullable = false)
    private boolean isBehind;

    @Column(name = "force_update", nullable = false)
    private boolean forceUpdate;

    @Column(name = "checked_at", nullable = false)
    private Date checkedAt;
}
