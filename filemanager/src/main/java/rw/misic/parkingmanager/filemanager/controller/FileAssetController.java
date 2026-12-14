package rw.misic.parkingmanager.filemanager.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import rw.misic.parkingmanager.utilities.api.ApiResponse;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

@RestController
@RequestMapping("/api/v1/files")
@Tag(name = "FileManager", description = "Generic file upload/download with Tika MIME sniff + sha256 dedup")
public class FileAssetController {

    private static final Logger log = LoggerFactory.getLogger(FileAssetController.class);

    private final FileAssetService service;
    private final FileStorageService storage;

    public FileAssetController(FileAssetService service, FileStorageService storage) {
        this.service = service;
        this.storage = storage;
    }

    @Operation(summary = "Upload a file (multipart). Returns metadata including the new id.",
            description = "Set labels via PATCH after the upload — a JSON blob doesn't belong in " +
                    "a query string.")
    @RequiresValidToken
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<FileAssetDto> upload(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "visibility", required = false) FileVisibility visibility,
            HttpServletRequest http
    ) {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        return ApiResponse.ok(service.upload(sid, file, visibility, null), "uploaded");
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
     * Stream the bytes back. PUBLIC files skip auth; PRIVATE goes through the matrix.
     *
     * <p>Writes directly to the servlet {@link ServletOutputStream} via
     * {@link FileChannel#transferTo}. On Linux + Tomcat this lands as a {@code sendfile(2)}
     * syscall — true zero-copy, no intermediate buffer. Spring Boot 4 stopped auto-registering
     * {@code ResourceRegionHttpMessageConverter} so the previous approach crashed
     * ({@code HttpMessageNotWritableException}); doing Range handling by hand is both smaller
     * and faster anyway.
     */
    @Operation(summary = "Download the bytes. Range-aware; attachment disposition; detected MIME.")
    @GetMapping("/{id}/content")
    public void content(
            @PathVariable String id,
            @RequestHeader(value = "Range", required = false) String rangeHeader,
            HttpServletRequest http,
            HttpServletResponse response
    ) throws IOException {
        String sid = (String) http.getAttribute(TokenValidationInterceptor.ATTR_SESSION_ID);
        FileAsset asset = service.requireReadable(sid, id);
        Path path = storage.resolve(asset.getStorageUri());
        long total = Files.size(path);

        response.setHeader(HttpHeaders.CONTENT_TYPE, asset.getMimeDetected());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"" + asset.getId() + "." + asset.getExtension() + "\"");
        response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader(HttpHeaders.ETAG, "\"" + asset.getSha256() + "\"");

        Range range = parseRange(rangeHeader, total);
        if (range == null) {
            // Malformed / out-of-bounds Range.
            response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes */" + total);
            response.setStatus(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE.value());
            return;
        }

        long length = range.end - range.start + 1;
        response.setHeader(HttpHeaders.CONTENT_LENGTH, Long.toString(length));
        if (range.partial) {
            response.setHeader(HttpHeaders.CONTENT_RANGE,
                    "bytes " + range.start + "-" + range.end + "/" + total);
            response.setStatus(HttpStatus.PARTIAL_CONTENT.value());
        } else {
            response.setStatus(HttpStatus.OK.value());
        }

        try (FileChannel in = FileChannel.open(path, StandardOpenOption.READ);
             WritableByteChannel out = Channels.newChannel(response.getOutputStream())) {
            long transferred = 0;
            while (transferred < length) {
                long n = in.transferTo(range.start + transferred, length - transferred, out);
                if (n <= 0) break;
                transferred += n;
            }
        } catch (IOException ex) {
            // Client aborted (closed socket mid-transfer) — very common on resumable downloads.
            // Log quietly; can't write an error body now, the headers already went out.
            log.debug("download of {} aborted after transfer start: {}", asset.getId(), ex.getMessage());
        }
    }

    /** Null = malformed / unsatisfiable range; respond 416. */
    private static Range parseRange(String header, long total) {
        if (header == null || header.isBlank()) {
            return new Range(0, total - 1, total, false);
        }
        if (!header.startsWith("bytes=")) return null;
        String spec = header.substring(6).trim();
        // Only honour the first range (multi-range is rare and complicates sendfile).
        int comma = spec.indexOf(',');
        if (comma > 0) spec = spec.substring(0, comma).trim();
        int dash = spec.indexOf('-');
        if (dash < 0) return null;
        try {
            String startS = spec.substring(0, dash).trim();
            String endS   = spec.substring(dash + 1).trim();
            long start, end;
            if (startS.isEmpty()) {
                // Suffix form: "bytes=-N" → last N bytes
                long n = Long.parseLong(endS);
                if (n <= 0) return null;
                start = Math.max(0, total - n);
                end = total - 1;
            } else {
                start = Long.parseLong(startS);
                end = endS.isEmpty() ? total - 1 : Long.parseLong(endS);
            }
            if (start < 0 || end >= total || start > end) return null;
            return new Range(start, end, total, true);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private record Range(long start, long end, long total, boolean partial) {}
}
