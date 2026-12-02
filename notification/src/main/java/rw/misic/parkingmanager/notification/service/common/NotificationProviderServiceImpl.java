package rw.misic.parkingmanager.notification.service.common;

import org.springframework.stereotype.Service;
import rw.misic.parkingmanager.notification.models.common.NotificationProviderDto;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationProvider;
import rw.misic.parkingmanager.notification.repository.read.parking_manager.NotificationProviderReadRepository;
import rw.misic.parkingmanager.notification.repository.write.parking_manager.NotificationProviderWriteRepository;
import rw.misic.parkingmanager.utilities.service.AbstractCrudService;

@Service
public class NotificationProviderServiceImpl
        extends AbstractCrudService<NotificationProvider, String, NotificationProviderDto>
        implements NotificationProviderService {

    public NotificationProviderServiceImpl(
            NotificationProviderWriteRepository writeRepo,
            NotificationProviderReadRepository readRepo
    ) {
        super(writeRepo, readRepo, readRepo);
    }

    @Override
    protected NotificationProvider toEntity(NotificationProviderDto req) {
        NotificationProvider p = new NotificationProvider();
        p.setName(req.name());
        p.setKind(req.kind());
        p.setEnabled(req.enabled() != null && req.enabled());
        p.setPriority(req.priority());
        p.setConfiguration(req.configuration());
        return p;
    }

    @Override
    protected void applyUpdate(NotificationProvider existing, NotificationProviderDto req) {
        if (req.name() != null) existing.setName(req.name());
        if (req.kind() != null) existing.setKind(req.kind());
        if (req.enabled() != null) existing.setEnabled(req.enabled());
        if (req.priority() != null) existing.setPriority(req.priority());
        if (req.configuration() != null) existing.setConfiguration(req.configuration());
    }

    @Override
    protected String entityName() {
        return "NotificationProvider";
    }
}
