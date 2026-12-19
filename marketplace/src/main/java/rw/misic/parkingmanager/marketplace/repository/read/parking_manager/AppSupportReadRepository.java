package rw.misic.parkingmanager.marketplace.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.marketplace.models.database.parking_manager.AppSupport;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Optional;

@Repository
public interface AppSupportReadRepository
        extends ReadOnlyRepository<AppSupport, String>, FilterableRepository<AppSupport> {

    /**
     * Pick the "top" enabled row for the given app — lowest {@code ordering}, ties broken by
     * newest {@code created_date}. Mobile's {@code /by-app} + {@code /resolve} endpoints read
     * this.
     */
    Optional<AppSupport> findFirstByAppIdAndEnabledTrueAndDeletedAtIsNullOrderByOrderingAscCreatedDateDesc(String appId);
}
