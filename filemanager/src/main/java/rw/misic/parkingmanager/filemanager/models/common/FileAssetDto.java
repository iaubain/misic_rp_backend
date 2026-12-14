package rw.misic.parkingmanager.filemanager.models.common;

import io.swagger.v3.oas.annotations.media.Schema;
import rw.misic.parkingmanager.filemanager.models.database.parking_manager.FileAsset;
import tools.jackson.databind.JsonNode;

import java.util.Date;

/**
 * Mobile-facing projection of {@link FileAsset}. Hides the {@code storage_uri} (internal) and
 * returns a {@code downloadUrl} so clients don't need to compute it. {@code deduplicated} tells
 * the uploader whether the bytes were reused from an existing row.
 */
@Schema(description = "File metadata projection returned on upload / GET / PATCH.")
public record FileAssetDto(
        String id,
        String originalName,
        String mimeDeclared,
        String mimeDetected,
        String extension,
        long sizeBytes,
        String sha256,
        String ownerUserId,
        FileVisibility visibility,
        JsonNode labels,
        FileScanStatus scanStatus,
        String scanMessage,
        Date scannedAt,
        String downloadUrl,
        Date createdDate,
        Date updatedDate
) {
    public static FileAssetDto from(FileAsset f) {
        if (f == null) return null;
        return new FileAssetDto(
                f.getId(),
                f.getOriginalName(),
                f.getMimeDeclared(),
                f.getMimeDetected(),
                f.getExtension(),
                f.getSizeBytes(),
                f.getSha256(),
                f.getOwnerUserId(),
                f.getVisibility(),
                f.getLabels(),
                f.getScanStatus(),
                f.getScanMessage(),
                f.getScannedAt(),
                "/api/v1/files/" + f.getId() + "/content",
                f.getCreatedDate(),
                f.getUpdatedDate()
        );
    }
}
