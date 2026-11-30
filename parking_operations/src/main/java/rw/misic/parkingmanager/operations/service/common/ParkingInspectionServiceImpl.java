package rw.misic.parkingmanager.operations.service.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.operations.config.ParkingOperationsProperties;
import rw.misic.parkingmanager.operations.models.common.InspectionStatus;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingInspectionCall;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingInspectionCallReadRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.ParkingInspectionCallWriteRepository;
import rw.misic.parkingmanager.operations.service.event.InspectionActionedEvent;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.exception.ResourceNotFoundException;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;

@Service
public class ParkingInspectionServiceImpl implements ParkingInspectionService {

    private static final Logger log = LoggerFactory.getLogger(ParkingInspectionServiceImpl.class);

    private final ParkingInspectionCallWriteRepository writeRepo;
    private final ParkingInspectionCallReadRepository readRepo;
    private final ApplicationEventPublisher events;
    private final ParkingOperationsProperties props;

    public ParkingInspectionServiceImpl(
            ParkingInspectionCallWriteRepository writeRepo,
            ParkingInspectionCallReadRepository readRepo,
            ApplicationEventPublisher events,
            ParkingOperationsProperties props
    ) {
        this.writeRepo = writeRepo;
        this.readRepo = readRepo;
        this.events = events;
        this.props = props;
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public ParkingInspectionCall stillInParking(RequestBaseData ctx, String inspectionId) {
        ParkingInspectionCall insp = requireOngoing(inspectionId);
        insp.setInspectionStatus(InspectionStatus.USER_COMPLETED);
        insp.setInspectionMessage("user confirmed still in parking");
        insp.setUpdatedBy(currentUser(ctx));
        ParkingInspectionCall saved = writeRepo.save(insp);
        events.publishEvent(new InspectionActionedEvent(
                saved.getId(), saved.getParkingLogId(),
                InspectionActionedEvent.Action.STILL_IN_PARKING));
        log.info("inspection[{}] on log {} resolved: STILL_IN_PARKING", saved.getId(), saved.getParkingLogId());
        return saved;
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public ParkingInspectionCall outOfParking(RequestBaseData ctx, String inspectionId) {
        ParkingInspectionCall insp = requireOngoing(inspectionId);
        insp.setInspectionStatus(InspectionStatus.USER_COMPLETED);
        insp.setInspectionMessage("user confirmed out of parking");
        insp.setUpdatedBy(currentUser(ctx));
        ParkingInspectionCall saved = writeRepo.save(insp);
        events.publishEvent(new InspectionActionedEvent(
                saved.getId(), saved.getParkingLogId(),
                InspectionActionedEvent.Action.OUT_OF_PARKING));
        log.info("inspection[{}] on log {} resolved: OUT_OF_PARKING", saved.getId(), saved.getParkingLogId());
        return saved;
    }

    @Override
    public ParkingInspectionCall getById(RequestBaseData ctx, String id) {
        return readRepo.findById(id).orElseThrow(() ->
                ResourceNotFoundException.of("ParkingInspectionCall", id));
    }

    @Override
    public PageResponse<ParkingInspectionCall> filter(RequestBaseData ctx, FilterRequest filter) {
        return readRepo.filter(filter);
    }

    private ParkingInspectionCall requireOngoing(String id) {
        ParkingInspectionCall insp = readRepo.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("ParkingInspectionCall", id));
        if (insp.getInspectionStatus() != InspectionStatus.ONGOING) {
            throw ApplicationException.conflict("INSPECTION_ALREADY_RESOLVED",
                    "inspection " + id + " is already " + insp.getInspectionStatus());
        }
        return insp;
    }

    private static String currentUser(RequestBaseData ctx) {
        if (ctx == null || ctx.authorization() == null || ctx.authorization().isBlank()) return "system";
        return "authenticated";
    }
}
