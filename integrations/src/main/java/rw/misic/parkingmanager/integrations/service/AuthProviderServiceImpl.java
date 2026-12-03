package rw.misic.parkingmanager.integrations.service;

import org.springframework.stereotype.Service;
import rw.misic.parkingmanager.integrations.models.common.AuthProviderDto;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.AuthProvider;
import rw.misic.parkingmanager.integrations.repository.read.parking_manager.AuthProviderReadRepository;
import rw.misic.parkingmanager.integrations.repository.write.parking_manager.AuthProviderWriteRepository;
import rw.misic.parkingmanager.utilities.service.AbstractCrudService;

@Service
public class AuthProviderServiceImpl
        extends AbstractCrudService<AuthProvider, String, AuthProviderDto>
        implements AuthProviderService {

    public AuthProviderServiceImpl(AuthProviderWriteRepository writeRepo, AuthProviderReadRepository readRepo) {
        super(writeRepo, readRepo, readRepo);
    }

    @Override
    protected AuthProvider toEntity(AuthProviderDto req) {
        AuthProvider a = new AuthProvider();
        a.setName(req.name());
        a.setKind(req.kind());
        a.setEnabled(req.enabled() == null || req.enabled());
        a.setConfiguration(req.configuration());
        return a;
    }

    @Override
    protected void applyUpdate(AuthProvider existing, AuthProviderDto req) {
        if (req.name() != null) existing.setName(req.name());
        if (req.kind() != null) existing.setKind(req.kind());
        if (req.enabled() != null) existing.setEnabled(req.enabled());
        if (req.configuration() != null) existing.setConfiguration(req.configuration());
    }

    @Override
    protected String entityName() { return "AuthProvider"; }
}
