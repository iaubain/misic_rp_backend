package rw.misic.parkingmanager.payment.service.common;

import org.springframework.stereotype.Service;
import rw.misic.parkingmanager.payment.models.common.PaymentMethodDto;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentMethod;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PaymentMethodReadRepository;
import rw.misic.parkingmanager.payment.repository.write.parking_manager.PaymentMethodWriteRepository;
import rw.misic.parkingmanager.utilities.service.AbstractCrudService;

@Service
public class PaymentMethodServiceImpl
        extends AbstractCrudService<PaymentMethod, String, PaymentMethodDto>
        implements PaymentMethodService {

    public PaymentMethodServiceImpl(PaymentMethodWriteRepository writeRepo, PaymentMethodReadRepository readRepo) {
        super(writeRepo, readRepo, readRepo);
    }

    @Override
    protected PaymentMethod toEntity(PaymentMethodDto r) {
        PaymentMethod m = new PaymentMethod();
        m.setName(r.name());
        m.setAlias(r.alias());
        m.setIcon(r.icon());
        m.setKind(r.kind());
        m.setIntegrationTemplate(r.integrationTemplate());
        m.setEnabled(r.enabled() == null || r.enabled());
        m.setPriority(r.priority());
        m.setFormConfig(r.formConfig());
        m.setResponseMapping(r.responseMapping());
        m.setCallbackMapping(r.callbackMapping());
        m.setCheckStatusTemplate(r.checkStatusTemplate());
        m.setCheckStatusConfig(r.checkStatusConfig());
        return m;
    }

    @Override
    protected void applyUpdate(PaymentMethod m, PaymentMethodDto r) {
        if (r.name() != null) m.setName(r.name());
        if (r.alias() != null) m.setAlias(r.alias());
        if (r.icon() != null) m.setIcon(r.icon());
        if (r.kind() != null) m.setKind(r.kind());
        if (r.integrationTemplate() != null) m.setIntegrationTemplate(r.integrationTemplate());
        if (r.enabled() != null) m.setEnabled(r.enabled());
        if (r.priority() != null) m.setPriority(r.priority());
        if (r.formConfig() != null) m.setFormConfig(r.formConfig());
        if (r.responseMapping() != null) m.setResponseMapping(r.responseMapping());
        if (r.callbackMapping() != null) m.setCallbackMapping(r.callbackMapping());
        if (r.checkStatusTemplate() != null) m.setCheckStatusTemplate(r.checkStatusTemplate());
        if (r.checkStatusConfig() != null) m.setCheckStatusConfig(r.checkStatusConfig());
    }

    @Override
    protected String entityName() { return "PaymentMethod"; }
}
