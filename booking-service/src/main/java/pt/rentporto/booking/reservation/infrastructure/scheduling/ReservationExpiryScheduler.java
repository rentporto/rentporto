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
import pt.rentporto.booking.reservation.application.service.ReservationExpiry;
import pt.rentporto.messaging.lock.SchedulerLocks;

/**
 * Looks for the reservations to expire at a fixed interval, on one replica at a time (ADR-18).
 */
@Component
@EnableConfigurationProperties(ReservationExpiryProperties.class)
class ReservationExpiryScheduler implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ReservationExpiryScheduler.class);
    private static final String LOCK_NAME = "reservation-expiry";
    private static final Duration LOCK_AT_MOST_FOR = Duration.ofMinutes(5);

    private final ReservationExpiry expiry;
    private final SchedulerLocks locks;
    private final Duration pollInterval;
    private ScheduledExecutorService scheduler;

    ReservationExpiryScheduler(ReservationExpiry expiry, SchedulerLocks locks, ReservationExpiryProperties properties) {
        this.expiry = expiry;
        this.locks = locks;
        this.pollInterval = properties.pollInterval();
    }

    @Override
    public void start() {
        scheduler = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name(LOCK_NAME).factory());
        long delay = pollInterval.toMillis();
        scheduler.scheduleWithFixedDelay(this::expireOnOneReplica, delay, delay, TimeUnit.MILLISECONDS);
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

    private void expireOnOneReplica() {
        try {
            locks.runOnOneReplica(LOCK_NAME, LOCK_AT_MOST_FOR, expiry::expireOverdue);
        } catch (RuntimeException e) {
            log.warn("Reservation expiry run failed; trying again on the next run", e);
        }
    }
}
