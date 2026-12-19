package rw.misic.parkingmanager.marketplace.service.common;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.marketplace.models.common.PublishAppSupportRequest;
import rw.misic.parkingmanager.marketplace.models.database.parking_manager.AppSupport;
import rw.misic.parkingmanager.marketplace.repository.read.parking_manager.AppSupportReadRepository;
import rw.misic.parkingmanager.marketplace.repository.write.parking_manager.AppSupportWriteRepository;
import rw.misic.parkingmanager.utilities.exception.ResourceNotFoundException;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

import java.util.Date;
import java.util.Optional;

@Service
public class AppSupportServiceImpl implements AppSupportService {

    private final AppSupportReadRepository readRepo;
    private final AppSupportWriteRepository writeRepo;

    public AppSupportServiceImpl(AppSupportReadRepository readRepo,
                                 AppSupportWriteRepository writeRepo) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public AppSupport create(PublishAppSupportRequest request) {
        AppSupport row = new AppSupport();
        row.setName(request.name());
        row.setAppId(request.appId());
        row.setContentVersion(request.contentVersion() == null ? 1 : request.contentVersion());
        row.setContent(request.content());
        row.setEnabled(request.enabled() == null || request.enabled());
        return writeRepo.save(row);
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public AppSupport getById(String id) {
        return readRepo.findById(id).orElseThrow(() ->
                ResourceNotFoundException.of("AppSupport", id));
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public Optional<AppSupport> getByAppId(String appId) {
        if (appId == null || appId.isBlank()) return Optional.empty();
        return readRepo.findFirstByAppIdAndEnabledTrueAndDeletedAtIsNullOrderByCreatedDateDesc(appId);
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public PageResponse<AppSupport> filter(FilterRequest filter) {
        return readRepo.filter(filter == null ? new FilterRequest() : filter);
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public AppSupport softDelete(String id) {
        AppSupport row = writeRepo.findById(id).orElseThrow(() ->
                ResourceNotFoundException.of("AppSupport", id));
        row.setDeletedAt(new Date());
        return writeRepo.save(row);
    }
}
