package rw.misic.parkingmanager.utilities.service;

import tools.jackson.databind.JsonNode;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.JpaRepository;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.exception.ResourceNotFoundException;
import rw.misic.parkingmanager.utilities.models.database.BaseEntity;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.query.PageResponse;

import java.util.Date;
import java.util.List;
import java.util.Map;

@RequiredArgsConstructor
public abstract class AbstractCrudService<E, K, D> implements CrudService<E, K, D> {

    protected final JpaRepository<E, K> writeRepo;
    protected final JpaRepository<E, K> readRepo;
    protected final FilterableRepository<E> readSpecRepo;

    /** Convert incoming DTO to a fresh entity (for create / bulkCreate). */
    protected abstract E toEntity(D request);

    /** Apply fields from DTO onto an existing entity (for update). Nulls in DTO are ignored. */
    protected abstract void applyUpdate(E existing, D request);

    /** Human-readable entity name for error messages. */
    protected abstract String entityName();

    @Override
    public E create(RequestBaseData ctx, D request) {
        E entity = toEntity(request);
        stampCreated(entity, ctx);
        return saveOrConflict(entity);
    }

    @Override
    @Transactional
    public List<E> createBulk(RequestBaseData ctx, List<D> requests) {
        return requests.stream().map(r -> create(ctx, r)).toList();
    }

    @Override
    public E getById(RequestBaseData ctx, K id) {
        return readRepo.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of(entityName(), id));
    }

    @Override
    public PageResponse<E> filter(RequestBaseData ctx, FilterRequest filter) {
        return readSpecRepo.filter(filter);
    }

    @Override
    public E update(RequestBaseData ctx, K id, D request) {
        E existing = getById(ctx, id);
        applyUpdate(existing, request);
        stampUpdated(existing, ctx);
        return saveOrConflict(existing);
    }

    @Override
    public E patch(RequestBaseData ctx, K id, Map<String, Object> patches) {
        if (patches == null || patches.isEmpty()) {
            throw ApplicationException.badRequest("EMPTY_PATCH", "patch body is empty");
        }
        E existing = getById(ctx, id);
        JsonNode patchNode = UtilSerializer.toJsonNode(patches);
        E patched = UtilSerializer.applyPatch(existing, patchNode);
        stampUpdated(patched, ctx);
        return saveOrConflict(patched);
    }

    @Override
    public E delete(RequestBaseData ctx, K id) {
        E existing = getById(ctx, id);
        if (existing instanceof BaseEntity be) {
            be.setDeletedAt(new Date());
            be.setUpdatedBy(currentUser(ctx));
            return writeRepo.save(existing);
        }
        writeRepo.delete(existing);
        return existing;
    }

    protected void stampCreated(E entity, RequestBaseData ctx) {
        if (entity instanceof BaseEntity be) {
            be.setCreatedBy(currentUser(ctx));
        }
    }

    protected void stampUpdated(E entity, RequestBaseData ctx) {
        if (entity instanceof BaseEntity be) {
            be.setUpdatedBy(currentUser(ctx));
        }
    }

    /**
     * Resolve the current acting user from the request context — profile.phoneNumber when
     * present on the JWT, falling back to sid, then to the literal {@code "system"}. Signature
     * is NOT verified here; audit columns are informational only.
     */
    protected String currentUser(RequestBaseData ctx) {
        return rw.misic.parkingmanager.utilities.UtilJwt.auditSubject(
                ctx == null ? null : ctx.authorization());
    }

    private E saveOrConflict(E entity) {
        try {
            return writeRepo.save(entity);
        } catch (DataIntegrityViolationException ex) {
            throw ApplicationException.conflict("CONSTRAINT_VIOLATION",
                    "data integrity violation on " + entityName());
        }
    }
}
