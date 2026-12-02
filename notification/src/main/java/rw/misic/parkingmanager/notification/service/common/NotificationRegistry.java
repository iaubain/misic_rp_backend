package rw.misic.parkingmanager.notification.service.common;

import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.notification.service.sender.NotificationSender;
import rw.misic.parkingmanager.notification_util.NotificationKind;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Round-robin pool per kind. The loader calls {@link #replacePool} on refresh; readers
 * (the dispatcher) call {@link #snapshot} + {@link #next}. Swaps are atomic (volatile
 * reference), so a refresh never leaves a half-built pool visible.
 */
@Component
public class NotificationRegistry {

    private final Map<NotificationKind, List<NotificationSender>> pools = new ConcurrentHashMap<>();
    private final Map<NotificationKind, AtomicInteger> cursors = new ConcurrentHashMap<>();

    public void replacePool(NotificationKind kind, List<NotificationSender> fresh) {
        pools.put(kind, List.copyOf(fresh));
        cursors.computeIfAbsent(kind, k -> new AtomicInteger());
    }

    /** Immutable snapshot for a kind — safe to iterate without worrying about refresh. */
    public List<NotificationSender> snapshot(NotificationKind kind) {
        return pools.getOrDefault(kind, Collections.emptyList());
    }

    /** Pick the next sender in the round-robin, or {@code null} if the pool is empty. */
    public NotificationSender next(NotificationKind kind) {
        List<NotificationSender> pool = snapshot(kind);
        if (pool.isEmpty()) return null;
        AtomicInteger cursor = cursors.computeIfAbsent(kind, k -> new AtomicInteger());
        int idx = Math.floorMod(cursor.getAndIncrement(), pool.size());
        return pool.get(idx);
    }

    public int size(NotificationKind kind) {
        return snapshot(kind).size();
    }
}
