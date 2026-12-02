package rw.misic.parkingmanager.notification.repository.read.parking_manager;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.notification.models.common.NotificationStatus;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationMessageLog;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Date;
import java.util.List;

@Repository
public interface NotificationMessageLogReadRepository
        extends ReadOnlyRepository<NotificationMessageLog, String>, FilterableRepository<NotificationMessageLog> {

    /** PENDING rows inside the retry lookback window whose attempt_count is below the cap. */
    @Query("""
            select m from NotificationMessageLog m
             where m.deletedAt is null
               and m.status = :status
               and m.createdDate >= :since
               and m.attemptCount < :maxAttempts
             order by coalesce(m.lastAttemptAt, m.createdDate) asc
            """)
    List<NotificationMessageLog> findRetryCandidates(
            @Param("status") NotificationStatus status,
            @Param("since") Date since,
            @Param("maxAttempts") int maxAttempts,
            Pageable pageable);

    /** Terminal-state rows older than the archive horizon. Picked up by the nightly archive scheduler. */
    @Query("""
            select m from NotificationMessageLog m
             where m.deletedAt is null
               and m.status in :statuses
               and coalesce(m.deliveredAt, m.lastAttemptAt, m.createdDate) <= :olderThan
            """)
    List<NotificationMessageLog> findArchiveCandidates(
            @Param("statuses") List<NotificationStatus> statuses,
            @Param("olderThan") Date olderThan,
            Pageable pageable);
}
