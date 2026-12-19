package rw.misic.parkingmanager.marketplace.service.common;

import rw.misic.parkingmanager.marketplace.models.common.CheckUpdateResponse;
import rw.misic.parkingmanager.marketplace.models.common.PublishReleaseRequest;
import rw.misic.parkingmanager.marketplace.models.database.parking_manager.AppRelease;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

public interface MarketplaceService {

    CheckUpdateResponse checkUpdate(String appName,
                                    String packageName,
                                    String countryCode,
                                    int clientVersionCode,
                                    String clientVersionName,
                                    String deviceSerialNumber);

    AppRelease publish(PublishReleaseRequest request);

    AppRelease setEnabled(String id, boolean enabled);

    AppRelease getById(String id);

    PageResponse<AppRelease> filter(FilterRequest filter);

    /**
     * Dry-run of the {@code checkUpdate} resolver — returns the row the mobile would see right
     * now for this (app, package, country). Null when no enabled release exists.
     */
    AppRelease effective(String appName, String packageName, String countryCode);

    /**
     * Disable the current highest-enabled release for (app, package, country) so the previous
     * enabled release becomes effective. Returns the new effective release (or null if nothing
     * is enabled anymore).
     */
    AppRelease rollback(String appName, String packageName, String countryCode);

    /** Attach / detach a support row to an existing release. {@code supportId == null} or
     *  blank clears the pin. The link is optional — publish does not require it, and it can
     *  be added or removed any time without re-publishing the release. */
    AppRelease setSupport(String releaseId, String supportId);
}
