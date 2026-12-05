package pt.rentporto.booking.reservation.infrastructure.scheduling;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.reservation.application.service.ReservationNoShows;
import pt.rentporto.messaging.lock.SchedulerLocks;

/**
 * Looks for the reservations not picked up at a fixed interval, on one replica at a time (ADR-18).
 */
@Component
@EnableConfigurationProperties(ReservationNoShowProperties.class)
class ReservationNoShowScheduler implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ReservationNoShowScheduler.class);
    private static final String LOCK_NAME = "reservation-no-shows";
    private static final Duration LOCK_AT_MOST_FOR = Duration.ofMinutes(5);

    private final ReservationNoShows noShows;
    private final SchedulerLocks locks;
    private final Duration pollInterval;
    private ScheduledExecutorService scheduler;

    ReservationNoShowScheduler(
            ReservationNoShows noShows, SchedulerLocks locks, ReservationNoShowProperties properties) {
        this.noShows = noShows;
        this.locks = locks;
        this.pollInterval = properties.pollInterval();
    }

    @Override
    public void start() {
        scheduler = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name(LOCK_NAME).factory());
        long delay = pollInterval.toMillis();
        scheduler.scheduleWithFixedDelay(this::markOnOneReplica, delay, delay, TimeUnit.MILLISECONDS);
    }

    @Override
    public void stop() {
        scheduler.shutdownNow();
        scheduler = null;
    }

    @Override
    public boolean isRunning() {
        return scheduler != null;
    }

    private void markOnOneReplica() {
        try {
            locks.runOnOneReplica(LOCK_NAME, LOCK_AT_MOST_FOR, noShows::markNoShows);
        } catch (RuntimeException e) {
            log.warn("No-show run failed; trying again on the next run", e);
        }
    }
}
