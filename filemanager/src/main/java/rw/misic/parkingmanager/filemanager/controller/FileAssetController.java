package rw.misic.parkingmanager.filemanager.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourceRegion;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import rw.misic.parkingmanager.filemanager.models.common.FileAssetDto;
import rw.misic.parkingmanager.filemanager.models.common.FileVisibility;
import rw.misic.parkingmanager.filemanager.models.common.PatchFileRequest;
import rw.misic.parkingmanager.filemanager.models.database.parking_manager.FileAsset;
import rw.misic.parkingmanager.filemanager.service.common.FileAssetService;
import rw.misic.parkingmanager.filemanager.service.common.FileStorageService;
import rw.misic.parkingmanager.identity.security.RequiresValidToken;
import rw.misic.parkingmanager.identity.security.TokenValidationInterceptor;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import tools.jackson.databind.JsonNode;

import java.nio.file.Path;
import java.util.List;

@RestController
@RequestMapping("/api/v1/files")
@Tag(name = "FileManager", description = "Generic file upload/download with Tika MIME sniff + sha256 dedup")
public class FileAssetController {

    private final FileAssetService service;
    private final FileStorageService storage;

    public FileAssetController(FileAssetService service, FileStorageService storage) {
        this.service = service;
        this.storage = storage;
    }

    @Operation(summary = "Upload a file (multipart). Returns metadata including the new id.")
    @RequiresValidToken
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<FileAssetDto> upload(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "visibility", required = false) FileVisibility visibility,
            @RequestParam(value = "labels", required = false) String labelsJson,
            HttpServletRequest http
    ) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        JsonNode labels = (labelsJson == null || labelsJson.isBlank())
                ? null
                : UtilSerializer.toJsonNode(UtilSerializer.fromJsonString(labelsJson, Object.class));
        return ApiResponse.ok(service.upload(sid, file, visibility, labels), "uploaded");
    }

    @Operation(summary = "Get file metadata (no bytes).")
    @GetMapping("/{id}")
    public ApiResponse<FileAssetDto> getDetails(
            @PathVariable String id, HttpServletRequest http
    ) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(service.getDetails(sid, id));
    }

    @Operation(summary = "Edit allowed metadata: originalName, visibility, labels.")
    @RequiresValidToken
    @PatchMapping("/{id}")
    public ApiResponse<FileAssetDto> patch(
            @PathVariable String id,
            @RequestBody PatchFileRequest request,
            HttpServletRequest http
    ) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(service.patch(sid, id, request), "updated");
    }

    @Operation(summary = "Soft-delete a file. GC cron hard-deletes bytes after the retention window.")
    @RequiresValidToken
    @DeleteMapping("/{id}")
    public ApiResponse<FileAssetDto> delete(
            @PathVariable String id, HttpServletRequest http
    ) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(service.softDelete(sid, id), "deleted");
    }

    @Operation(summary = "Filter files (respects the access matrix).")
    @RequiresValidToken
    @PostMapping("/filter")
    public ApiResponse<PageResponse<FileAsset>> filter(
            @RequestBody FilterRequest filter, HttpServletRequest http
    ) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(service.filter(sid, filter));
    }

    /**
     * Stream the bytes back. PUBLIC files skip auth; PRIVATE goes through the matrix. Range
     * requests come back as 206 with a single ResourceRegion. Rely on
     * {@link FileSystemResource} + Tomcat's default streaming so we don't materialise the file
     * in memory — the heap stays flat for 100MB APK downloads.
     */
    @Operation(summary = "Download the bytes. Range-aware; attachment disposition; detected MIME.")
    @GetMapping("/{id}/content")
    public ResponseEntity<Object> content(
            @PathVariable String id,
            @RequestHeader(value = "Range", required = false) String rangeHeader,
            HttpServletRequest http
    ) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        FileAsset asset = service.requireReadable(sid, id);
        Path path = storage.resolve(asset.getStorageUri());
        FileSystemResource resource = new FileSystemResource(path);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(asset.getMimeDetected()));
        headers.set(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"" + asset.getId() + "." + asset.getExtension() + "\"");
        headers.set(HttpHeaders.ACCEPT_RANGES, "bytes");
        headers.set("X-Content-Type-Options", "nosniff");
        headers.setETag("\"" + asset.getSha256() + "\"");

        if (rangeHeader == null || rangeHeader.isBlank()) {
            headers.setContentLength(asset.getSizeBytes());
            return ResponseEntity.ok().headers(headers).body((Object) resource);
        }

        List<HttpRange> ranges;
        try {
            ranges = HttpRange.parseRanges(rangeHeader);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                    .headers(headers).build();
        }
        List<ResourceRegion> regions = ranges.stream()
                .map(r -> r.toResourceRegion(resource))
                .toList();
        Object body = regions.size() == 1 ? regions.get(0) : regions;
        return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT).headers(headers).body(body);
    }
}
