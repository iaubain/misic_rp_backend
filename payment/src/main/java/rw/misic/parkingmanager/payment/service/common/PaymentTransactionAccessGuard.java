package rw.misic.parkingmanager.payment.service.common;

import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.identity_util.IdentityUtil;
import rw.misic.parkingmanager.identity_util.SessionLite;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentTransaction;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.query.FilterCriterion;
import rw.misic.parkingmanager.utilities.query.FilterOperator;
import rw.misic.parkingmanager.utilities.query.FilterRequest;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;

/**
 * Centralises payment-transaction access rules for conductors (role 4).
 *
 * <ul>
 *   <li>Filter scoping — role 4 gets {@code userId = <current>} injected; everyone else sees
 *       all rows.</li>
 *   <li>Time-window scoping — the {@code #today} / {@code #archive} helpers pin the window
 *       with {@code createdDate &gt;=} / {@code &lt;} start-of-today so clients don't have to
 *       craft dates themselves.</li>
 *   <li>Ownership check — {@link #requireVisible} throws 403 when a conductor reads a row
 *       they don't own.</li>
 * </ul>
 *
 * The role id is sourced from the session (not from the request body) so clients can't fake it.
 */
@Component
public class PaymentTransactionAccessGuard {

    public static final int CONDUCTOR_ROLE_ID = 4;

    private final IdentityUtil identity;

    public PaymentTransactionAccessGuard(IdentityUtil identity) {
        this.identity = identity;
    }

    public SessionLite requireSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw ApplicationException.unauthorized("PAYMENT_SESSION_REQUIRED",
                    "authenticated session required");
        }
        SessionLite s = identity.findSession(sessionId)
                .orElseThrow(() -> ApplicationException.unauthorized("PAYMENT_SESSION_INVALID",
                        "session " + sessionId + " not found or no longer active"));
        if (!s.active()) {
            throw ApplicationException.unauthorized("PAYMENT_SESSION_INACTIVE",
                    "session " + sessionId + " is inactive");
        }
        return s;
    }

    public boolean isConductor(SessionLite s) {
        return s != null && s.roleId() != null && s.roleId() == CONDUCTOR_ROLE_ID;
    }

    /** Clamp a filter to today's transactions, scoping to the caller's userId when role 4. */
    public FilterRequest today(FilterRequest base, SessionLite session) {
        return scoped(base, session, startOfToday(), null);
    }

    /** Clamp a filter to pre-today transactions (archive view), scoping to the caller when role 4. */
    public FilterRequest archive(FilterRequest base, SessionLite session) {
        return scoped(base, session, null, startOfToday());
    }

    /** 403 if a conductor is trying to read someone else's row. No-op for other roles. */
    public void requireVisible(PaymentTransaction txn, SessionLite session) {
        if (txn == null) return;
        if (!isConductor(session)) return;
        if (session.userId() != null && session.userId().equals(txn.getUserId())) return;
        throw new ApplicationException(403, "PAYMENT_TXN_FORBIDDEN",
                "conductors may only view payment transactions they initiated");
    }

    /* ---------------- helpers ---------------- */

    private FilterRequest scoped(FilterRequest base, SessionLite session, Date createdFromInclusive,
                                 Date createdBeforeExclusive) {
        FilterRequest f = base == null ? new FilterRequest() : base;
        if (f.getFilters() == null) f.setFilters(new ArrayList<>());
        if (isConductor(session)) {
            f.getFilters().add(new FilterCriterion("userId", FilterOperator.EQ, session.userId(), false));
        }
        if (createdFromInclusive != null) {
            f.getFilters().add(new FilterCriterion("createdDate", FilterOperator.GTE, createdFromInclusive, false));
        }
        if (createdBeforeExclusive != null) {
            f.getFilters().add(new FilterCriterion("createdDate", FilterOperator.LT, createdBeforeExclusive, false));
        }
        return f;
    }

    private static Date startOfToday() {
        return Date.from(LocalDate.now(ZoneId.systemDefault())
                .atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
