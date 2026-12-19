package rw.misic.parkingmanager.service;

import org.springframework.stereotype.Service;
import rw.misic.parkingmanager.filemanager.config.FileManagerProperties;
import rw.misic.parkingmanager.identity.config.AuthProperties;
import rw.misic.parkingmanager.location.config.LocationProperties;
import rw.misic.parkingmanager.models.MobileSettings;
import rw.misic.parkingmanager.operations.config.ParkingOperationsProperties;
import rw.misic.parkingmanager.payment.config.PaymentProperties;

import java.util.Date;
import java.util.List;

/**
 * Assembles the {@link MobileSettings} view from each module's properties beans. Pure function
 * of the running config — no DB reads, no caching.
 */
@Service
public class MobileSettingsService {

    private final AuthProperties auth;
    private final ParkingOperationsProperties ops;
    private final LocationProperties location;
    private final PaymentProperties payment;
    private final FileManagerProperties fileManager;

    public MobileSettingsService(AuthProperties auth,
                                 ParkingOperationsProperties ops,
                                 LocationProperties location,
                                 PaymentProperties payment,
                                 FileManagerProperties fileManager) {
        this.auth = auth;
        this.ops = ops;
        this.location = location;
        this.payment = payment;
        this.fileManager = fileManager;
    }

    public MobileSettings snapshot() {
        return new MobileSettings(
                new MobileSettings.AuthBlock(
                        auth.getAccessTokenTtlMinutes(),
                        auth.getRefreshTokenTtlMinutes()
                ),
                new MobileSettings.InspectionBlock(
                        ops.getInspection().getIntervalMinutes(),
                        ops.getInspection().getDueMinutes(),
                        ops.getVerification().getTimeoutMinutes()
                ),
                new MobileSettings.LocationBlock(
                        location.getBatch().getMaxFixes(),
                        location.getProbe().getStaleMinutes(),
                        toCadence(location.getCadence().getShiftBackground()),
                        toCadence(location.getCadence().getDispatchActive())
                ),
                new MobileSettings.PaymentBlock(
                        (int) (payment.getStatusCheck().getSchedulerFixedDelayMs() / 1000),
                        (int) payment.getRecon().getSchedulerFixedDelayMs(),
                        payment.getPostSettleRecheck().getMinDelayMs(),
                        payment.getPostSettleRecheck().getMaxDelayMs()
                ),
                new MobileSettings.FilemanagerBlock(
                        fileManager.getMaxSizeBytes(),
                        fileManager.getUpload().getMaxConcurrentPerUser(),
                        List.copyOf(fileManager.getAllowMimes())
                ),
                new Date()
        );
    }

    private static MobileSettings.LocationBlock.CadenceProfile toCadence(
            LocationProperties.Cadence.Profile p) {
        return new MobileSettings.LocationBlock.CadenceProfile(
                p.getSeconds(),
                p.getMinMoveMeters(),
                p.getMaxSilenceMinutes()
        );
    }
}
