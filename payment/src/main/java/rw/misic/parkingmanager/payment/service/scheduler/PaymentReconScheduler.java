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
import rw.misic.parkingmanager.integration_util.IntegrationCallResult;
import rw.misic.parkingmanager.integration_util.IntegrationUtil;
import rw.misic.parkingmanager.payment.config.PaymentProperties;
import rw.misic.parkingmanager.payment.models.common.PaymentStatus;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PendingTransactionRecon;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PaymentTransactionReadRepository;
import rw.misic.parkingmanager.payment.repository.read.parking_manager.PendingTransactionReconReadRepository;
import rw.misic.parkingmanager.payment.repository.write.parking_manager.PaymentTransactionWriteRepository;
import rw.misic.parkingmanager.payment.repository.write.parking_manager.PendingTransactionReconWriteRepository;
import rw.misic.parkingmanager.payment.service.event.PaymentResultPublisher;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bulk-reconciliation scheduler. Walks {@code pending_transaction_recon} rows that are due,
 * calls the upstream recon feed scoped to the row's user + a time window around its creation,
 * matches each returned item back to a local {@link PaymentTransaction} via the recon-matcher
 * SQL, and marks matches as SUCCESS.
 *
 * <p>Structure mirrors the status-check scheduler: short read TX for the find, HTTP call outside
 * any TX, short write TX for the update + row deletion. {@code @ConditionalOnProperty} keeps the
 * bean out of the context entirely when {@code payment.recon.enabled=false}.
 */
@Component
@ConditionalOnProperty(value = "payment.recon.enabled", havingValue = "true", matchIfMissing = true)
public class PaymentReconScheduler {

    private static final Logger log = LoggerFactory.getLogger(PaymentReconScheduler.class);
    private static final DateTimeFormatter UPSTREAM_DATETIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final PendingTransactionReconReadRepository reconReadRepo;
    private final PendingTransactionReconWriteRepository reconWriteRepo;
    private final PaymentTransactionReadRepository txnReadRepo;
    private final PaymentTransactionWriteRepository txnWriteRepo;
    private final IntegrationUtil integration;
    private final PaymentResultPublisher publisher;
    private final PaymentProperties props;

    public PaymentReconScheduler(PendingTransactionReconReadRepository reconReadRepo,
                                 PendingTransactionReconWriteRepository reconWriteRepo,
                                 PaymentTransactionReadRepository txnReadRepo,
                                 PaymentTransactionWriteRepository txnWriteRepo,
                                 IntegrationUtil integration,
                                 PaymentResultPublisher publisher,
                                 PaymentProperties props) {
        this.reconReadRepo = reconReadRepo;
        this.reconWriteRepo = reconWriteRepo;
        this.txnReadRepo = txnReadRepo;
        this.txnWriteRepo = txnWriteRepo;
        this.integration = integration;
        this.publisher = publisher;
        this.props = props;
    }

    @Scheduled(fixedDelayString = "${payment.recon.scheduler-fixed-delay-ms:12000}",
            initialDelayString = "${payment.recon.scheduler-initial-delay-ms:60000}")
    @SchedulerLock(name = "PaymentReconScheduler.tick",
            lockAtMostFor = "PT5M", lockAtLeastFor = "PT5S")
    public void tick() {
        List<PendingTransactionRecon> due = findDue();
        if (due.isEmpty()) return;
        log.info("payment recon: picked {} due row(s)", due.size());
        for (PendingTransactionRecon r : due) {
            try {
                reconOne(r.getId());
            } catch (Exception ex) {
                log.warn("recon tick for {} threw: {}", r.getId(), ex.getMessage());
            }
        }
    }

    @Transactional(readOnly = true, transactionManager = "parkingManagerReadTransactionManager")
    protected List<PendingTransactionRecon> findDue() {
        return reconReadRepo.findDue(new Date(),
                PageRequest.of(0, props.getRecon().getBatchSize()));
    }

    /** Orchestrator — NOT {@code @Transactional}. Loads the plan in a short TX, HTTP outside
     *  any TX, applies in a short TX. */
    protected void reconOne(String reconId) {
        ReconPlan plan = loadPlan(reconId);
        if (plan == null) return;

        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("startDateTime",   plan.startDateTime);
        ctx.put("endDateTime",     plan.endDateTime);
        ctx.put("createdByUserId", plan.userId);

        String corr = "recon:" + reconId + ":" + System.nanoTime();
        IntegrationCallResult result = integration.invokeSync(
                props.getRecon().getTemplateName(), ctx, corr);

        applyRecon(reconId, plan, result);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    protected ReconPlan loadPlan(String reconId) {
        PendingTransactionRecon r = reconWriteRepo.findById(reconId).orElse(null);
        if (r == null) return null;
        long win0 = props.getRecon().getApiWindowStartOffsetMs();
        long winMs = props.getRecon().getApiWindowMs();
        Date start = new Date(r.getReconCreatedAt().getTime() - win0);
        Date end   = new Date(r.getReconCreatedAt().getTime() + winMs);
        return new ReconPlan(r.getUserId(), r.getReconCreatedAt(),
                format(start), format(end));
    }

    /**
     * Phase 3 — parse the recon response, match each item against local rows, update + publish on
     * match. Row is deleted on any match; otherwise {@code next_recon} is bumped by {@code missBackoffMs}.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW,
            transactionManager = "parkingManagerWriteTransactionManager")
    protected void applyRecon(String reconId, ReconPlan plan, IntegrationCallResult result) {
        PendingTransactionRecon row = reconWriteRepo.findById(reconId).orElse(null);
        if (row == null) return;

        if (result == null || !result.success()) {
            String err = result == null ? "no response" : result.errorCode() + ": " + result.errorMessage();
            log.warn("recon {} upstream error: {}", reconId, err);
            bumpBackoff(row);
            return;
        }

        List<Map<String, Object>> items = extractItems(result.responseBody());
        boolean anyMatch = false;
        for (Map<String, Object> item : items) {
            PaymentTransaction matched = tryMatch(plan, item);
            if (matched == null) continue;
            anyMatch = true;
            applyToTxn(matched, item);
        }

        if (anyMatch) {
            row.setDone(true);
            reconWriteRepo.save(row);
            log.info("recon {} matched {} item(s); row marked done (cleanup will sweep)",
                    reconId, items.size());
        } else {
            bumpBackoff(row);
        }
    }

    private void bumpBackoff(PendingTransactionRecon row) {
        row.setNextRecon(new Date(System.currentTimeMillis() + props.getRecon().getMissBackoffMs()));
        reconWriteRepo.save(row);
    }

    private PaymentTransaction tryMatch(ReconPlan plan, Map<String, Object> item) {
        BigDecimal amount = toBigDecimal(item.get("amount"));
        String numberPlate = str(item.get("numberPlate"));
        String paidBy = str(item.get("paidBy"));
        if (amount == null || numberPlate == null || paidBy == null) return null;

        Date windowStart = new Date(plan.createdAt.getTime() - props.getRecon().getMatchStartOffsetMs());
        Date windowEnd   = new Date(plan.createdAt.getTime() + props.getRecon().getMatchEndOffsetMs());
        return txnReadRepo.findReconMatch(plan.userId, amount, numberPlate, paidBy,
                windowStart, windowEnd).orElse(null);
    }

    private void applyToTxn(PaymentTransaction txn, Map<String, Object> item) {
        // Idempotent — already terminal rows are left alone; we still delete the pending_recon
        // row at the caller level because the match itself is the signal that we're done.
        if (txn.getStatus() == PaymentStatus.SUCCESS || txn.getStatus() == PaymentStatus.FAILED) {
            return;
        }
        String upstreamId = str(item.get("id"));
        if (upstreamId != null) txn.setUpstreamRef(upstreamId);
        txn.setStatus(PaymentStatus.SUCCESS);
        txn.setRespondedAt(new Date());
        txn.setNextCheckStatusAt(null);
        txn.setMappedResponse(UtilSerializer.toJsonNode(item));
        PaymentTransaction saved = txnWriteRepo.save(txn);
        publisher.publish(saved, item);
        log.info("recon matched payment {} -> upstream {}", saved.getId(), upstreamId);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> extractItems(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) return List.of();
        try {
            JsonNode root = UtilSerializer.toJsonNode(UtilSerializer.fromJsonString(rawBody, Object.class));
            if (root == null || !root.isObject()) return List.of();
            JsonNode arr = root.path("paymentsTransactionsList");
            if (arr.isMissingNode() || arr.isNull() || !arr.isArray()) return List.of();
            List<Map<String, Object>> out = UtilSerializer.fromJsonNode(arr,
                    new tools.jackson.core.type.TypeReference<>() {});
            return out == null ? List.of() : out;
        } catch (Exception ex) {
            log.warn("recon response parse failed: {}", ex.getMessage());
            return List.of();
        }
    }

    private static BigDecimal toBigDecimal(Object o) {
        if (o == null) return null;
        try { return new BigDecimal(String.valueOf(o)); }
        catch (NumberFormatException ex) { return null; }
    }

    private static String str(Object o) { return o == null ? null : String.valueOf(o); }

    private static String format(Date d) {
        return LocalDateTime.ofInstant(d.toInstant(), ZoneId.systemDefault()).format(UPSTREAM_DATETIME);
    }

    /** Snapshot built in phase 1, carried through the HTTP call into phase 3. */
    protected record ReconPlan(String userId, Date createdAt, String startDateTime, String endDateTime) {}
}
