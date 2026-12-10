package rw.misic.parkingmanager.marketplace.models.common;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Response shape returned by {@code GET /application/checkUpdate}. Matches the existing
 * upstream MarketPlace API the mobile already parses — booleans serialised as strings
 * ({@code "true"}, {@code "false"}) so legacy clients don't break.
 */
@Schema(description = "Mobile version-control response. Booleans are strings for legacy-mobile compatibility.")
public record CheckUpdateResponse(
        String isBehind,
        String forceUpdate,
        String downloadUrl,
        int versionCode,
        String packageName,
        String appName,
        String countryCode
) {
    public static CheckUpdateResponse of(boolean isBehind, boolean forceUpdate,
                                         String downloadUrl, int versionCode,
                                         String packageName, String appName, String countryCode) {
        return new CheckUpdateResponse(
                Boolean.toString(isBehind),
                Boolean.toString(forceUpdate),
                downloadUrl,
                versionCode,
                packageName,
                appName,
                countryCode
        );
    }
}
