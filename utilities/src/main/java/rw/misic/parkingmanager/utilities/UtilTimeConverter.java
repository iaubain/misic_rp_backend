package rw.misic.parkingmanager.utilities;

import lombok.extern.slf4j.Slf4j;

import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Slf4j
public final class UtilTimeConverter {

    private static final double JITTER_FACTOR_MIN = 0.8;
    private static final double JITTER_FACTOR_MAX = 1.2;
    private static final long MAX_DELAY_HOURS = 1;

    private static final Map<TimeUnit, ChronoUnit> UNIT_MAP = Map.of(
            TimeUnit.NANOSECONDS, ChronoUnit.NANOS,
            TimeUnit.MICROSECONDS, ChronoUnit.MICROS,
            TimeUnit.MILLISECONDS, ChronoUnit.MILLIS,
            TimeUnit.SECONDS, ChronoUnit.SECONDS,
            TimeUnit.MINUTES, ChronoUnit.MINUTES,
            TimeUnit.HOURS, ChronoUnit.HOURS,
            TimeUnit.DAYS, ChronoUnit.DAYS
    );

    private UtilTimeConverter() {
    }

    public static ChronoUnit toChronoUnit(TimeUnit unit) {
        return UNIT_MAP.getOrDefault(unit, ChronoUnit.SECONDS);
    }

    public static TimeUnit getTimeUnit(String timeUnit) {
        try {
            return TimeUnit.valueOf(timeUnit);
        } catch (Exception e) {
            log.error("Fallback to TimeUnit.SECONDS. Invalid time unit {}", timeUnit, e);
        }
        return TimeUnit.SECONDS;
    }

    public static long calculateExponentialBackoffWithJitter(TimeUnit timeUnit, long delay, int retryCount) {
        long exponentialDelay = (long) (delay * Math.pow(2, retryCount - 1));
        double jitter = JITTER_FACTOR_MIN + (Math.random() * (JITTER_FACTOR_MAX - JITTER_FACTOR_MIN));
        long delayWithJitter = (long) (exponentialDelay * jitter);
        long cappedJitter = Math.min(delayWithJitter, getMaxDelay(timeUnit));

        log.info("Task jitter generation. Time unit: {}, seed delay: {}, jitter: {}, retry count: {}",
                timeUnit, delay, cappedJitter, retryCount);

        return cappedJitter;
    }

    private static long getMaxDelay(TimeUnit timeUnit) {
        return switch (timeUnit) {
            case SECONDS -> MAX_DELAY_HOURS * 3600L;
            case MINUTES -> MAX_DELAY_HOURS * 60L;
            case MILLISECONDS -> MAX_DELAY_HOURS * 3600_000L;
            case HOURS -> MAX_DELAY_HOURS;
            case DAYS -> MAX_DELAY_HOURS / 24L;
            default -> MAX_DELAY_HOURS * 3600L;
        };
    }
}
