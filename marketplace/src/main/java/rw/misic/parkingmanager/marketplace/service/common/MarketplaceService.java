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
}
