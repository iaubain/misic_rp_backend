package rw.misic.parkingmanager.utilities.service;

import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

import java.util.List;
import java.util.Map;

public interface CrudService<E, K, D> {

    E create(RequestBaseData ctx, D request);

    List<E> createBulk(RequestBaseData ctx, List<D> requests);

    E getById(RequestBaseData ctx, K id);

    PageResponse<E> filter(RequestBaseData ctx, FilterRequest filter);

    E update(RequestBaseData ctx, K id, D request);

    E patch(RequestBaseData ctx, K id, Map<String, Object> patches);

    E delete(RequestBaseData ctx, K id);
}
