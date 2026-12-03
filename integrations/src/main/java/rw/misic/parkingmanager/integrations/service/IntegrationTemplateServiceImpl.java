package rw.misic.parkingmanager.integrations.service;

import org.springframework.stereotype.Service;
import rw.misic.parkingmanager.integrations.models.common.IntegrationTemplateDto;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.IntegrationTemplate;
import rw.misic.parkingmanager.integrations.repository.read.parking_manager.IntegrationTemplateReadRepository;
import rw.misic.parkingmanager.integrations.repository.write.parking_manager.IntegrationTemplateWriteRepository;
import rw.misic.parkingmanager.utilities.service.AbstractCrudService;

@Service
public class IntegrationTemplateServiceImpl
        extends AbstractCrudService<IntegrationTemplate, String, IntegrationTemplateDto>
        implements IntegrationTemplateService {

    public IntegrationTemplateServiceImpl(IntegrationTemplateWriteRepository writeRepo,
                                          IntegrationTemplateReadRepository readRepo) {
        super(writeRepo, readRepo, readRepo);
    }

    @Override
    protected IntegrationTemplate toEntity(IntegrationTemplateDto r) {
        IntegrationTemplate t = new IntegrationTemplate();
        t.setName(r.name());
        t.setMethod(r.method());
        t.setUrlTemplate(r.urlTemplate());
        t.setHeaders(r.headers());
        t.setBodyContentType(r.bodyContentType());
        t.setBodyTemplate(r.bodyTemplate());
        t.setAuthProviderName(r.authProviderName());
        t.setTimeoutMs(r.timeoutMs() != null ? r.timeoutMs() : 30_000L);
        t.setRetry(r.retry());
        t.setSuccessCriteria(r.successCriteria());
        t.setErrorMapping(r.errorMapping());
        t.setResponseMapping(r.responseMapping());
        t.setRedactKeys(r.redactKeys());
        t.setEnabled(r.enabled() == null || r.enabled());
        return t;
    }

    @Override
    protected void applyUpdate(IntegrationTemplate t, IntegrationTemplateDto r) {
        if (r.name() != null) t.setName(r.name());
        if (r.method() != null) t.setMethod(r.method());
        if (r.urlTemplate() != null) t.setUrlTemplate(r.urlTemplate());
        if (r.headers() != null) t.setHeaders(r.headers());
        if (r.bodyContentType() != null) t.setBodyContentType(r.bodyContentType());
        if (r.bodyTemplate() != null) t.setBodyTemplate(r.bodyTemplate());
        if (r.authProviderName() != null) t.setAuthProviderName(r.authProviderName());
        if (r.timeoutMs() != null) t.setTimeoutMs(r.timeoutMs());
        if (r.retry() != null) t.setRetry(r.retry());
        if (r.successCriteria() != null) t.setSuccessCriteria(r.successCriteria());
        if (r.errorMapping() != null) t.setErrorMapping(r.errorMapping());
        if (r.responseMapping() != null) t.setResponseMapping(r.responseMapping());
        if (r.redactKeys() != null) t.setRedactKeys(r.redactKeys());
        if (r.enabled() != null) t.setEnabled(r.enabled());
    }

    @Override
    protected String entityName() { return "IntegrationTemplate"; }
}
