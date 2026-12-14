package rw.misic.parkingmanager.filemanager.service.common;

import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.filemanager.config.FileManagerProperties;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Per-user concurrency gate: at most {@code maxConcurrentPerUser} simultaneous uploads.
 * tryAcquire waits up to {@code acquireTimeoutMs}; if no slot opens it throws 429.
 *
 * <p>The semaphore map grows unbounded in principle — one entry per user id that's ever
 * uploaded. In practice this is bounded by active conductor count (hundreds, not millions),
 * so leaving entries around is fine. GC on logout could be added later.
 */
@Component
public class UploadGate {

    private final FileManagerProperties props;
    private final ConcurrentMap<String, Semaphore> perUser = new ConcurrentHashMap<>();

    public UploadGate(FileManagerProperties props) {
        this.props = props;
    }

    public void acquire(String userId) {
        if (userId == null) userId = "anonymous";
        Semaphore sem = perUser.computeIfAbsent(userId,
                k -> new Semaphore(props.getUpload().getMaxConcurrentPerUser(), true));
        try {
            boolean got = sem.tryAcquire(props.getUpload().getAcquireTimeoutMs(), TimeUnit.MILLISECONDS);
            if (!got) {
                throw new ApplicationException(429, "UPLOAD_CONCURRENCY_EXCEEDED",
                        "max " + props.getUpload().getMaxConcurrentPerUser()
                                + " concurrent uploads already in flight for this user");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApplicationException.conflict("UPLOAD_INTERRUPTED",
                    "upload wait interrupted");
        }
    }

    public void release(String userId) {
        if (userId == null) userId = "anonymous";
        Semaphore sem = perUser.get(userId);
        if (sem != null) sem.release();
    }
}
