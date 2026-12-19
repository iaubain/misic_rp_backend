package rw.misic.parkingmanager.payment.service.scheduler;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.integration_util.IntegrationUtil;
import rw.misic.parkingmanager.operations.models.common.ParkingStatus;
import rw.misic.parkingmanager.operations.models.database.parking_manager.ParkingLog;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.ParkingLogReadRepository;
import rw.misic.parkingmanager.payment.config.PaymentProperties;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PendingDebtRecheck;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PendingDebtRecheckReadRepository;
import rw.misic.parkingmanager.payment.repository.write.parking_manager.PendingDebtRecheckWriteRepository;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Drains the {@link PendingDebtRecheck} outbox. Per due row:
 * <ol>
 *   <li>Load the parking log. If it's not ONGOING anymore (closed / verification), drop the
 *       row — no point refreshing a dead balance.</li>
 *   <li>Fire {@code misic-get-vehicle-debt} with {@code correlationId = parkingLogId} so the
 *       existing {@code ParkingIntegrationResultBridge} picks up the result and the
 *       {@code ParkingBalanceListener} writes it back to the log. We reuse all of the balance
 *       plumbing — this path only decides "when to fire again".</li>
 *   <li>Delete the row (fire-and-forget — one attempt by default).</li>
 * </ol>
 */
@Component
@ConditionalOnProperty(value = "payment.post-settle-recheck.enabled",
        havingValue = "true", matchIfMissing = true)
public class PostSettleDebtRecheckScheduler {

    private static final Logger log = LoggerFactory.getLogger(PostSettleDebtRecheckScheduler.class);
    private static final String TPL_GET_DEBT = "misic-get-vehicle-debt";

    private final PendingDebtRecheckReadRepository readRepo;
    private final PendingDebtRecheckWriteRepository writeRepo;
    private final ParkingLogReadRepository parkingLogRepo;
    private final IntegrationUtil integration;
    private final PaymentProperties props;

    public PostSettleDebtRecheckScheduler(PendingDebtRecheckReadRepository readRepo,
                                          PendingDebtRecheckWriteRepository writeRepo,
                                          ParkingLogReadRepository parkingLogRepo,
                                          IntegrationUtil integration,
                                          PaymentProperties props) {
        this.readRepo = readRepo;
        this.writeRepo = writeRepo;
        this.parkingLogRepo = parkingLogRepo;
        this.integration = integration;
        this.props = props;
    }

    @Scheduled(fixedDelayString = "${payment.post-settle-recheck.tick-fixed-delay-ms:10000}",
            initialDelayString = "${payment.post-settle-recheck.tick-fixed-delay-ms:10000}")
    @SchedulerLock(name = "PostSettleDebtRecheckScheduler.tick",
            lockAtMostFor = "PT2M", lockAtLeastFor = "PT5S")
    public void tick() {
        List<PendingDebtRecheck> due = findDue();
        if (due.isEmpty()) return;
        log.info("post-settle recheck: picked {} due row(s)", due.size());
        for (PendingDebtRecheck row : due) {
            try {
                processOne(row.getId());
            } catch (Exception ex) {
                log.warn("post-settle recheck for {} threw: {}", row.getId(), ex.getMessage());
            }
        }
    }

    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    protected List<PendingDebtRecheck> findDue() {
        return readRepo.findDue(new Date(),
                PageRequest.of(0, props.getPostSettleRecheck().getBatchSize()));
    }

    /**
     * Short write TX — reload, decide, dispatch, delete. The HTTP call itself is async (fired
     * via {@link IntegrationUtil#invokeAsync}) so it doesn't hold a connection past this TX.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    protected void processOne(String id) {
        PendingDebtRecheck row = writeRepo.findById(id).orElse(null);
        if (row == null) return;

        ParkingLog pl = parkingLogRepo.findById(row.getParkingLogId()).orElse(null);
        if (pl == null) {
            writeRepo.delete(row);
            return;
        }
        if (pl.getStatus() != ParkingStatus.ONGOING) {
            log.debug("post-settle recheck: log {} is {} — dropping", pl.getId(), pl.getStatus());
            writeRepo.delete(row);
            return;
        }

        if (row.getAttempts() >= props.getPostSettleRecheck().getMaxAttempts()) {
            log.warn("post-settle recheck: log {} exhausted after {} attempts — dropping",
                    pl.getId(), row.getAttempts());
            writeRepo.delete(row);
            return;
        }

        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("plateNumber", pl.getVehicleNumberPlate());
        integration.invokeAsync(TPL_GET_DEBT, ctx, pl.getId());
        row.setAttempts(row.getAttempts() + 1);

        // One-shot by default — delete after dispatch. If maxAttempts grows later, we only
        // delete once attempts cap out at the top of the loop.
        if (row.getAttempts() >= props.getPostSettleRecheck().getMaxAttempts()) {
            writeRepo.delete(row);
        } else {
            writeRepo.save(row);
        }
        log.info("post-settle recheck: re-fired debt fetch for log {} (plate {}, attempt {})",
                pl.getId(), pl.getVehicleNumberPlate(), row.getAttempts());
    }
}
