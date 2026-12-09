package rw.misic.parkingmanager.location.repository.read.parking_manager;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.location.models.database.parking_manager.UserLocation;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserLocationReadRepository
        extends ReadOnlyRepository<UserLocation, String>, FilterableRepository<UserLocation> {

    /** Most recent fix for a device — used by the probe listener's staleness check. */
    Optional<UserLocation> findFirstByDeviceSerialNumberOrderByCreatedDateDesc(String deviceSerialNumber);

    /**
     * Picks rows ready to archive — anything with {@code keepPerUser} or more rows
     * created AFTER it (for the same device serial). I.e. the N newest per device
     * stay live, everything else moves. Ordered oldest-first so we drain steadily.
     *
     * <p>Native-like JPQL — the correlated COUNT on the same table is cheap thanks
     * to the {@code (device_serial_number, created_date)} compound index.
     */
    @Query("""
            select u from UserLocation u
             where u.deletedAt is null
               and :keepPerUser <= (
                    select count(x) from UserLocation x
                     where x.deviceSerialNumber = u.deviceSerialNumber
                       and x.deletedAt is null
                       and x.createdDate > u.createdDate
               )
             order by u.createdDate asc
            """)
    List<UserLocation> findArchiveCandidates(@Param("keepPerUser") long keepPerUser,
                                             Pageable pageable);
}
