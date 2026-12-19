package rw.misic.parkingmanager.marketplace.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.marketplace.models.database.parking_manager.AppSupport;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Optional;

@Repository
public interface AppSupportReadRepository
        extends ReadOnlyRepository<AppSupport, String>, FilterableRepository<AppSupport> {

    /** Newest enabled row for the given app. Mobile's {@code by-app} endpoint reads this. */
    Optional<AppSupport> findFirstByAppIdAndEnabledTrueAndDeletedAtIsNullOrderByCreatedDateDesc(String appId);
}
