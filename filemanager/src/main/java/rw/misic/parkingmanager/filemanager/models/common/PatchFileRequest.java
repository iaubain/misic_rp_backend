package rw.misic.parkingmanager.filemanager.models.common;

import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/**
 * Editable metadata on an existing file. All fields optional — null means "leave as is".
 */
public record PatchFileRequest(
        @Size(max = 500) String originalName,
        FileVisibility visibility,
        JsonNode labels
) {
}
