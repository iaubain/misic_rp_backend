package rw.misic.parkingmanager.marketplace.models.common;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Date;

/**
 * Admin request to publish a new app release. Server stamps {@code releasedAt} if the caller
 * omits it. Enabled defaults to true (new builds are usually live right away; flip it off via
 * the disable endpoint if staging-only).
 */
public record PublishReleaseRequest(
        @NotBlank @Size(max = 120)  String appName,
        @NotBlank @Size(max = 200)  String packageName,
        @NotBlank @Size(max = 8)    String countryCode,
        @Min(1)                     int    versionCode,
        @Size(max = 60)             String versionName,
        @NotBlank @Size(max = 500)  String downloadUrl,
                                    Boolean forceUpdate,
        @Min(1)                     Integer minSupportedVersionCode,
        @Size(max = 2000)           String releaseNotes,
                                    Date   releasedAt,
                                    Boolean enabled,
        /** Optional id of an existing {@code app_support} row to pin to this release. */
        @Size(max = 120)            String supportId
) {
}
