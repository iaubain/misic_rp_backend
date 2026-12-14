package rw.misic.parkingmanager.filemanager.models.database.parking_manager;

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
import rw.misic.parkingmanager.filemanager.models.common.FileScanStatus;
import rw.misic.parkingmanager.filemanager.models.common.FileVisibility;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;
import tools.jackson.databind.JsonNode;

import java.util.Date;

/**
 * One metadata row per upload. Multiple rows may share a {@code storage_uri} when sha256 dedup
 * kicks in — each upload keeps its own owner / visibility / labels but the bytes live once.
 */
@Entity
@Table(
        name = "file_assets",
        indexes = {
                @Index(name = "ix_file_assets_sha256", columnList = "sha256"),
                @Index(name = "ix_file_assets_owner", columnList = "owner_user_id"),
                @Index(name = "ix_file_assets_visibility_created", columnList = "visibility, created_date"),
                @Index(name = "ix_file_assets_scan_status", columnList = "scan_status")
        }
)
@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
public class FileAsset extends BaseEntity {

    @Column(name = "original_name", nullable = false, length = 500)
    private String originalName;

    @Column(name = "mime_declared", length = 200)
    private String mimeDeclared;

    @Column(name = "mime_detected", nullable = false, length = 200)
    private String mimeDetected;

    @Column(name = "extension", length = 20)
    private String extension;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "sha256", nullable = false, length = 64)
    private String sha256;

    /** Logical storage key — today {@code local:yyyy/MM/<uuid>}; MinIO/S3 would rewrite this.
     *  Dedup reuses the same uri across rows when sha256 matches. */
    @Column(name = "storage_uri", nullable = false, length = 500)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String storageUri;

    /** Real user id from the session that owned the upload. Not the audit phoneNumber. */
    @Column(name = "owner_user_id", nullable = false, length = 120)
    private String ownerUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "visibility", nullable = false, length = 16)
    private FileVisibility visibility = FileVisibility.PRIVATE;

    /** Operator-editable tags; shape is free (JSON). Useful for e.g. linking an APK to its
     *  marketplace release row ({@code {"appName":"...", "versionCode":35}}). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "labels")
    private JsonNode labels;

    @Enumerated(EnumType.STRING)
    @Column(name = "scan_status", nullable = false, length = 16)
    private FileScanStatus scanStatus = FileScanStatus.SKIPPED;

    @Column(name = "scan_message", length = 500)
    private String scanMessage;

    @Column(name = "scanned_at")
    private Date scannedAt;
}
