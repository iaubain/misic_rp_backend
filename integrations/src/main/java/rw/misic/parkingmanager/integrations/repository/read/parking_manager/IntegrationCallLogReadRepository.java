package rw.misic.parkingmanager.integrations.repository.read.parking_manager;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.IntegrationCallLog;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Date;
import java.util.List;

@Repository
public interface IntegrationCallLogReadRepository
        extends ReadOnlyRepository<IntegrationCallLog, String>, FilterableRepository<IntegrationCallLog> {

    @Query("""
            select l from IntegrationCallLog l
             where l.deletedAt is null
               and l.createdDate <= :olderThan
            """)
    List<IntegrationCallLog> findArchiveCandidates(@Param("olderThan") Date olderThan, Pageable pageable);
}
