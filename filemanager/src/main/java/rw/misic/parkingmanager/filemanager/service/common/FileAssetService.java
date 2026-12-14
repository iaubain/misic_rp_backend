package rw.misic.parkingmanager.filemanager.service.common;

import org.springframework.web.multipart.MultipartFile;
import rw.misic.parkingmanager.filemanager.models.common.FileAssetDto;
import rw.misic.parkingmanager.filemanager.models.common.FileVisibility;
import rw.misic.parkingmanager.filemanager.models.common.PatchFileRequest;
import rw.misic.parkingmanager.filemanager.models.database.parking_manager.FileAsset;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import tools.jackson.databind.JsonNode;

public interface FileAssetService {

    FileAssetDto upload(String sessionId,
                        MultipartFile file,
                        FileVisibility visibility,
                        JsonNode labels);

    FileAssetDto getDetails(String sessionId, String id);

    FileAssetDto patch(String sessionId, String id, PatchFileRequest req);

    PageResponse<FileAsset> filter(String sessionId, FilterRequest filter);

    FileAssetDto softDelete(String sessionId, String id);

    /** Resolve-for-read: returns the asset after passing the access matrix. */
    FileAsset requireReadable(String sessionId, String id);
}
