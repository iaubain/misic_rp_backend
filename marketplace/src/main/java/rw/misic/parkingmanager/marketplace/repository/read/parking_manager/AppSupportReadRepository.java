package rw.misic.parkingmanager.marketplace.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.marketplace.models.database.parking_manager.AppSupport;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Optional;

@Repository
public interface AppSupportReadRepository
        extends ReadOnlyRepository<AppSupport, String>, FilterableRepository<AppSupport> {

    /** Newest enabled row for the given app. Mobile's {@code /by-app} + {@code /resolve}
     *  endpoints read this. Per-block {@code order} inside the row's content JSON is a
     *  mobile-side rendering concern (see §12.9 rendering rules). */
    Optional<AppSupport> findFirstByAppIdAndEnabledTrueAndDeletedAtIsNullOrderByCreatedDateDesc(String appId);

    /** Idempotent-seed lookup — matches on the ops label. */
    Optional<AppSupport> findFirstByNameAndDeletedAtIsNull(String name);
}
