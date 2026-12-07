package rw.misic.parkingmanager.operations.service.common;

import rw.misic.parkingmanager.operations.models.common.ParkInRequest;
import rw.misic.parkingmanager.operations.models.common.ParkingLogDto;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

/**
 * Mobile-facing surface for parking logs. All reads return {@link ParkingLogDto} so the
 * conductor's session (profile, device, deployment) never leaks into peer responses.
 * Internal callers that need the full entity should go through the read repository
 * directly, not through this service.
 */
public interface ParkingLogService {

    /** {@code sessionId} comes from the caller's bearer token — never from the request body. */
    ParkingLogDto parkIn(RequestBaseData ctx, ParkInRequest request, String sessionId);

    /** {@code sessionId} comes from the caller's bearer token. */
    ParkingLogDto parkOut(RequestBaseData ctx, String parkingLogId, String sessionId);

    ParkingLogDto getById(RequestBaseData ctx, String id);

    PageResponse<ParkingLogDto> filter(RequestBaseData ctx, FilterRequest filter);
}
