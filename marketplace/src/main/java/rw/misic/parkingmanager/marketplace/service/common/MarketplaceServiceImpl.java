package rw.misic.parkingmanager.marketplace.service.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.marketplace.config.MarketplaceProperties;
import rw.misic.parkingmanager.marketplace.models.common.CheckUpdateResponse;
import rw.misic.parkingmanager.marketplace.models.common.PublishReleaseRequest;
import rw.misic.parkingmanager.marketplace.models.database.parking_manager.AppCheckLog;
import rw.misic.parkingmanager.marketplace.models.database.parking_manager.AppRelease;
import rw.misic.parkingmanager.marketplace.repository.read.parking_manager.AppReleaseReadRepository;
import rw.misic.parkingmanager.marketplace.repository.write.parking_manager.AppCheckLogWriteRepository;
import rw.misic.parkingmanager.marketplace.repository.write.parking_manager.AppReleaseWriteRepository;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.exception.ResourceNotFoundException;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;

import java.util.Date;
import java.util.List;

@Service
public class MarketplaceServiceImpl implements MarketplaceService {

    private static final Logger log = LoggerFactory.getLogger(MarketplaceServiceImpl.class);

    private final AppReleaseReadRepository  releaseReadRepo;
    private final AppReleaseWriteRepository releaseWriteRepo;
    private final AppCheckLogWriteRepository checkLogRepo;
    private final MarketplaceProperties props;

    public MarketplaceServiceImpl(AppReleaseReadRepository releaseReadRepo,
                                  AppReleaseWriteRepository releaseWriteRepo,
                                  AppCheckLogWriteRepository checkLogRepo,
                                  MarketplaceProperties props) {
        this.releaseReadRepo = releaseReadRepo;
        this.releaseWriteRepo = releaseWriteRepo;
        this.checkLogRepo = checkLogRepo;
        this.props = props;
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public CheckUpdateResponse checkUpdate(String appName, String packageName, String countryCode,
                                           int clientVersionCode, String clientVersionName,
                                           String deviceSerialNumber) {
        requireNotBlank("appName", appName);
        requireNotBlank("packageName", packageName);
        requireNotBlank("countryCode", countryCode);

        List<AppRelease> latestPage = releaseReadRepo.findLatestEnabled(
                appName, packageName, countryCode, PageRequest.of(0, 1));

        boolean isBehind;
        boolean forceUpdate;
        int recommendedVersion;
        String downloadUrl;

        if (latestPage.isEmpty()) {
            // Nothing published for this app/country yet — tell the mobile it's current.
            isBehind = false;
            forceUpdate = false;
            recommendedVersion = clientVersionCode;
            downloadUrl = null;
        } else {
            AppRelease latest = latestPage.getFirst();
            recommendedVersion = latest.getVersionCode();
            downloadUrl = latest.getDownloadUrl();

            if (clientVersionCode >= latest.getVersionCode()) {
                isBehind = false;
                forceUpdate = false;
            } else {
                isBehind = true;
                // forceUpdate = latest.forceUpdate
                //   OR  clientVersionCode < latest.minSupportedVersionCode (hard floor)
                //   OR  any enabled intermediate release has forceUpdate=true.
                boolean latestForces = latest.isForceUpdate();
                boolean belowFloor = latest.getMinSupportedVersionCode() != null
                        && clientVersionCode < latest.getMinSupportedVersionCode();
                boolean intermediateForces = !releaseReadRepo.findForceUpdateInRange(
                        appName, packageName, countryCode,
                        clientVersionCode, latest.getVersionCode()).isEmpty();
                forceUpdate = latestForces || belowFloor || intermediateForces;
            }
        }

        if (props.getCheckLog().isEnabled()) {
            writeCheckLog(deviceSerialNumber, appName, packageName, countryCode,
                    clientVersionCode, clientVersionName,
                    recommendedVersion, isBehind, forceUpdate);
        }

        return CheckUpdateResponse.of(isBehind, forceUpdate, downloadUrl,
                recommendedVersion, packageName, appName, countryCode);
    }

    private void writeCheckLog(String deviceSerialNumber, String appName, String packageName,
                               String countryCode, int clientVersionCode, String clientVersionName,
                               int recommendedVersion, boolean isBehind, boolean forceUpdate) {
        try {
            AppCheckLog row = new AppCheckLog();
            row.setDeviceSerialNumber(deviceSerialNumber);
            row.setAppName(appName);
            row.setPackageName(packageName);
            row.setCountryCode(countryCode);
            row.setClientVersionCode(clientVersionCode);
            row.setClientVersionName(clientVersionName);
            row.setRecommendedVersionCode(recommendedVersion);
            row.setBehind(isBehind);
            row.setForceUpdate(forceUpdate);
            row.setCheckedAt(new Date());
            checkLogRepo.save(row);
        } catch (Exception ex) {
            // Log-write must never break the actual response — swallow and move on.
            log.warn("failed to persist app_check_logs row for serial={} app={}/{}: {}",
                    deviceSerialNumber, appName, packageName, ex.getMessage());
        }
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public AppRelease publish(PublishReleaseRequest request) {
        releaseReadRepo.findFirstByAppNameAndPackageNameAndCountryCodeAndVersionCode(
                request.appName(), request.packageName(), request.countryCode(), request.versionCode())
                .ifPresent(prior -> {
                    throw new ApplicationException(409, "RELEASE_ALREADY_EXISTS",
                            "release " + prior.getId() + " already exists for "
                                    + request.appName() + "/" + request.countryCode()
                                    + " versionCode=" + request.versionCode());
                });

        AppRelease row = new AppRelease();
        row.setAppName(request.appName());
        row.setPackageName(request.packageName());
        row.setCountryCode(request.countryCode());
        row.setVersionCode(request.versionCode());
        row.setVersionName(request.versionName());
        row.setDownloadUrl(request.downloadUrl());
        row.setForceUpdate(Boolean.TRUE.equals(request.forceUpdate()));
        row.setMinSupportedVersionCode(request.minSupportedVersionCode());
        row.setReleaseNotes(request.releaseNotes());
        row.setReleasedAt(request.releasedAt() != null ? request.releasedAt() : new Date());
        row.setEnabled(request.enabled() == null || request.enabled());
        return releaseWriteRepo.save(row);
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public AppRelease setEnabled(String id, boolean enabled) {
        AppRelease row = releaseWriteRepo.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("AppRelease", id));
        if (row.isEnabled() == enabled) return row;
        row.setEnabled(enabled);
        return releaseWriteRepo.save(row);
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public AppRelease getById(String id) {
        return releaseReadRepo.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("AppRelease", id));
    }

    @Override
    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    public PageResponse<AppRelease> filter(FilterRequest filter) {
        return releaseReadRepo.filter(filter == null ? new FilterRequest() : filter);
    }

    private static void requireNotBlank(String name, String value) {
        if (value == null || value.isBlank()) {
            throw ApplicationException.badRequest("MARKETPLACE_PARAM_REQUIRED",
                    name + " is required");
        }
    }
}
