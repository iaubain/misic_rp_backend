package rw.misic.parkingmanager.marketplace.repository.read.parking_manager;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.marketplace.models.database.parking_manager.AppRelease;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AppReleaseReadRepository
        extends ReadOnlyRepository<AppRelease, String>, FilterableRepository<AppRelease> {

    /** Highest enabled release for this (app, package, country). */
    @Query("""
            select r from AppRelease r
             where r.deletedAt is null
               and r.enabled = true
               and r.appName = :appName
               and r.packageName = :packageName
               and r.countryCode = :countryCode
             order by r.versionCode desc
            """)
    List<AppRelease> findLatestEnabled(@Param("appName") String appName,
                                       @Param("packageName") String packageName,
                                       @Param("countryCode") String countryCode,
                                       org.springframework.data.domain.Pageable pageable);

    /** Any enabled release in {@code (clientVersionCode, latestVersionCode]} with forceUpdate=true.
     *  Used by the resolver to force-upgrade when a critical mid-version fix exists. */
    @Query("""
            select r from AppRelease r
             where r.deletedAt is null
               and r.enabled = true
               and r.forceUpdate = true
               and r.appName = :appName
               and r.packageName = :packageName
               and r.countryCode = :countryCode
               and r.versionCode > :clientVersionCode
               and r.versionCode <= :latestVersionCode
            """)
    List<AppRelease> findForceUpdateInRange(@Param("appName") String appName,
                                            @Param("packageName") String packageName,
                                            @Param("countryCode") String countryCode,
                                            @Param("clientVersionCode") int clientVersionCode,
                                            @Param("latestVersionCode") int latestVersionCode);

    Optional<AppRelease> findFirstByAppNameAndPackageNameAndCountryCodeAndVersionCode(
            String appName, String packageName, String countryCode, int versionCode);
}
