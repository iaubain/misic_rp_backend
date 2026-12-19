package rw.misic.parkingmanager.operations.service.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.operations.config.ParkingOperationsProperties;
import rw.misic.parkingmanager.operations.models.common.InspectionStatus;
import rw.misic.parkingmanager.operations.models.common.ParkingStatus;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingInspectionCall;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingInspectionCallArch;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLogArch;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingInspectionCallReadRepository;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingInspectionCallArchWriteRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingInspectionCallWriteRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingLogArchWriteRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingLogWriteRepository;
import rw.misic.parkingmanager.operations.service.event.InspectionArchivedEvent;
import rw.misic.parkingmanager.operations.service.event.ParkingLogArchivedEvent;

import java.time.Duration;
import java.util.Date;
import java.util.List;

/**
 * Daily (2am) archival: closed logs older than {@code archive.parking-log-age-days}
 * move to {@code parking_logs_arch}; closed inspections older than
 * {@code archive.inspection-age-days} move to {@code parking_inspection_calls_arch}.
 */
@Component
public class EndOfDayArchiveScheduler {

    private static final Logger log = LoggerFactory.getLogger(EndOfDayArchiveScheduler.class);

    private final ParkingLogReadRepository logReadRepo;
    private final ParkingLogWriteRepository logWriteRepo;
    private final ParkingLogArchWriteRepository logArchWriteRepo;
    private final ParkingInspectionCallReadRepository inspectionReadRepo;
    private final ParkingInspectionCallWriteRepository inspectionWriteRepo;
    private final ParkingInspectionCallArchWriteRepository inspectionArchWriteRepo;
    private final ApplicationEventPublisher events;
    private final ParkingOperationsProperties props;

    public EndOfDayArchiveScheduler(
            ParkingLogReadRepository logReadRepo,
            ParkingLogWriteRepository logWriteRepo,
            ParkingLogArchWriteRepository logArchWriteRepo,
            ParkingInspectionCallReadRepository inspectionReadRepo,
            ParkingInspectionCallWriteRepository inspectionWriteRepo,
            ParkingInspectionCallArchWriteRepository inspectionArchWriteRepo,
            ApplicationEventPublisher events,
            ParkingOperationsProperties props
    ) {
        this.logReadRepo = logReadRepo;
        this.logWriteRepo = logWriteRepo;
        this.logArchWriteRepo = logArchWriteRepo;
        this.inspectionReadRepo = inspectionReadRepo;
        this.inspectionWriteRepo = inspectionWriteRepo;
        this.inspectionArchWriteRepo = inspectionArchWriteRepo;
        this.events = events;
        this.props = props;
    }

    @Scheduled(cron = "${parking-operations.archive.scheduler-cron:0 0 2 * * *}")
    @SchedulerLock(name = "EndOfDayArchiveScheduler.runArchive", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public void runArchive() {
        Date logCutoff = minusDays(props.getArchive().getParkingLogAgeDays());
        Date inspCutoff = minusDays(props.getArchive().getInspectionAgeDays());

        archiveParkingLogs(logCutoff);
        archiveInspections(inspCutoff);
    }

    private void archiveParkingLogs(Date cutoff) {
        List<ParkingLog> old = logReadRepo.findAllByStatusAndCreatedDateLessThan(ParkingStatus.COMPLETED, cutoff);
        for (ParkingLog pl : old) {
            ParkingLogArch arch = new ParkingLogArch();
            arch.setId(pl.getId());
            arch.setVehicleNumberPlate(pl.getVehicleNumberPlate());
            arch.setVehicleType(pl.getVehicleType());
            arch.setVehicleTariffId(pl.getVehicleTariffType() == null ? null : pl.getVehicleTariffType().getId());
            arch.setParkInSessionId(pl.getParkInSession() == null ? null : pl.getParkInSession().getId());
            arch.setParkInTime(pl.getParkInTime());
            arch.setParkOutSessionId(pl.getParkOutSession() == null ? null : pl.getParkOutSession().getId());
            arch.setParkOutTime(pl.getParkOutTime());
            arch.setParkUnitSpent(pl.getParkUnitSpent());
            arch.setParkingCharges(pl.getParkingCharges());
            arch.setParkingChargeId(pl.getParkingChargeId());
            arch.setStatus(pl.getStatus());
            arch.setExistingBalance(pl.getExistingBalance());
            arch.setBillingRecorded(pl.isBillingRecorded());
            arch.setBillingUpstreamRef(pl.getBillingUpstreamRef());
            arch.setBillingLastError(pl.getBillingLastError());
            arch.setActions(pl.getActions());
            arch.setSubscription(pl.getSubscription());
            arch.setSubscriptionFetchedAt(pl.getSubscriptionFetchedAt());
            arch.setParkInLocationId(pl.getParkInLocationId());
            arch.setParkOutLocationId(pl.getParkOutLocationId());
            logArchWriteRepo.save(arch);
            logWriteRepo.delete(pl);
            events.publishEvent(new ParkingLogArchivedEvent(pl.getId()));
        }
        if (!old.isEmpty()) log.info("archive: {} parking log(s) moved to parking_logs_arch", old.size());
    }

    private void archiveInspections(Date cutoff) {
        List<ParkingInspectionCall> old =
                inspectionReadRepo.findAllByInspectionStatusNotAndCreatedDateLessThan(InspectionStatus.ONGOING, cutoff);
        for (ParkingInspectionCall insp : old) {
            ParkingInspectionCallArch arch = new ParkingInspectionCallArch();
            arch.setId(insp.getId());
            arch.setParkingLogId(insp.getParkingLogId());
            arch.setVehicleNumberPlate(insp.getVehicleNumberPlate());
            arch.setInspectionDue(insp.getInspectionDue());
            arch.setInspectionStatus(insp.getInspectionStatus());
            arch.setInspectionMessage(insp.getInspectionMessage());
            arch.setKind(insp.getKind());
            arch.setPendingParkingLogId(insp.getPendingParkingLogId());
            inspectionArchWriteRepo.save(arch);
            inspectionWriteRepo.delete(insp);
            events.publishEvent(new InspectionArchivedEvent(insp.getId()));
        }
        if (!old.isEmpty()) log.info("archive: {} inspection(s) moved to parking_inspection_calls_arch", old.size());
    }

    private static Date minusDays(int days) {
        return new Date(System.currentTimeMillis() - Duration.ofDays(days).toMillis());
    }
}
