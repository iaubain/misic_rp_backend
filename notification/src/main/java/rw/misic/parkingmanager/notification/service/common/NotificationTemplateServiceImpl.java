package rw.misic.parkingmanager.notification.service.common;

import org.springframework.stereotype.Service;
import rw.misic.parkingmanager.notification.models.common.NotificationTemplateDto;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationTemplate;
import rw.misic.parkingmanager.notification.repository.read.parking_manager.NotificationTemplateReadRepository;
import rw.misic.parkingmanager.notification.repository.write.parking_manager.NotificationTemplateWriteRepository;
import rw.misic.parkingmanager.utilities.service.AbstractCrudService;

@Service
public class NotificationTemplateServiceImpl
        extends AbstractCrudService<NotificationTemplate, String, NotificationTemplateDto>
        implements NotificationTemplateService {

    public NotificationTemplateServiceImpl(
            NotificationTemplateWriteRepository writeRepo,
            NotificationTemplateReadRepository readRepo
    ) {
        super(writeRepo, readRepo, readRepo);
    }

    @Override
    protected NotificationTemplate toEntity(NotificationTemplateDto req) {
        NotificationTemplate t = new NotificationTemplate();
        t.setName(req.name());
        t.setSubject(req.subject());
        t.setBody(req.body());
        t.setKinds(req.kinds());
        t.setMetadata(req.metadata());
        t.setEnabled(req.enabled() == null || req.enabled());
        return t;
    }

    @Override
    protected void applyUpdate(NotificationTemplate existing, NotificationTemplateDto req) {
        if (req.name() != null) existing.setName(req.name());
        if (req.subject() != null) existing.setSubject(req.subject());
        if (req.body() != null) existing.setBody(req.body());
        if (req.kinds() != null) existing.setKinds(req.kinds());
        if (req.metadata() != null) existing.setMetadata(req.metadata());
        if (req.enabled() != null) existing.setEnabled(req.enabled());
    }

    @Override
    protected String entityName() {
        return "NotificationTemplate";
    }
}
