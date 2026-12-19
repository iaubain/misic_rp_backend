package rw.misic.parkingmanager.marketplace.service.common;

import rw.misic.parkingmanager.marketplace.models.common.PublishAppSupportRequest;
import rw.misic.parkingmanager.marketplace.models.database.parking_manager.AppSupport;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

import java.util.Optional;

public interface AppSupportService {

    AppSupport create(PublishAppSupportRequest request);

    AppSupport getById(String id);

    Optional<AppSupport> getByAppId(String appId);

    PageResponse<AppSupport> filter(FilterRequest filter);

    AppSupport softDelete(String id);

    /**
     * Context-aware lookup — mobile passes the same tuple it uses for {@code checkUpdate}
     * ({@code appName}, {@code packageName}, {@code countryCode}, optional {@code versionCode}).
     * Resolves the applicable release and returns its pinned {@code supportId} row when set;
     * otherwise falls back to {@code getByAppId(appName)}. Null when nothing matches.
     */
    Optional<AppSupport> resolveForContext(String appName,
                                           String packageName,
                                           String countryCode,
                                           Integer versionCode);
}
