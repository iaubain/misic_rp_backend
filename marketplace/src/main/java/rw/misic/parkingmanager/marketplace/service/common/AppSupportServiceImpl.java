package rw.misic.parkingmanager.marketplace.service.common;

import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.marketplace.models.common.PublishAppSupportRequest;
import rw.misic.parkingmanager.marketplace.models.database.parking_manager.AppRelease;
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
    /** {@code @Lazy} because {@link MarketplaceServiceImpl} is implemented by the same class
     *  that also implements {@code AppUpdateResolver}, leading to a self-referential bean
     *  creation path when both services are wired in the same context. */
    private final MarketplaceService marketplace;

    public AppSupportServiceImpl(AppSupportReadRepository readRepo,
                                 AppSupportWriteRepository writeRepo,
                                 @Lazy MarketplaceService marketplace) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.marketplace = marketplace;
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
        row.setOrdering(request.ordering() == null ? 0 : request.ordering());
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
        return readRepo.findFirstByAppIdAndEnabledTrueAndDeletedAtIsNullOrderByOrderingAscCreatedDateDesc(appId);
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

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public Optional<AppSupport> resolveForContext(String appName, String packageName,
                                                  String countryCode, Integer versionCode) {
        if (appName == null || appName.isBlank()) return Optional.empty();

        // Step 1: resolve the applicable release — same logic the checkUpdate resolver uses.
        // When all three tuple inputs are present, prefer the release-pinned supportId.
        if (packageName != null && !packageName.isBlank()
                && countryCode != null && !countryCode.isBlank()) {
            AppRelease release = marketplace.effective(appName, packageName, countryCode);
            if (release != null && release.getSupportId() != null
                    && !release.getSupportId().isBlank()) {
                Optional<AppSupport> pinned = readRepo.findById(release.getSupportId())
                        .filter(s -> s.getDeletedAt() == null);
                if (pinned.isPresent()) return pinned;
                // Pinned row vanished (soft-deleted after the release was published) — fall
                // through to the by-app lookup so the mobile still gets something useful.
            }
        }

        // Step 2: fall back to the newest enabled support row for this appId.
        return getByAppId(appName);
    }
}
