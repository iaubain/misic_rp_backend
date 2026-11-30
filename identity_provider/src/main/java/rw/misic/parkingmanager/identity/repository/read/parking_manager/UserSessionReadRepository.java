package rw.misic.parkingmanager.identity.repository.read.parking_manager;

import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserSessionReadRepository
        extends ReadOnlyRepository<UserSession, String>, FilterableRepository<UserSession> {

    Optional<UserSession> findFirstByUserIdAndActiveTrueOrderBySessionStartsDesc(String userId);

    List<UserSession> findAllByUserIdOrderBySessionStartsDesc(String userId);

    List<UserSession> findAllByUserIdAndActiveTrueAndIdNot(String userId, String excludeId);

    List<UserSession> findAllByUserIdAndActiveTrueAndSessionStartsLessThan(String userId, java.util.Date startedBefore);
}
