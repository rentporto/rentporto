package pt.rentporto.booking.reservation.infrastructure.scheduling;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the expiry of the reservations not paid in time.
 *
 * @param pollInterval delay between two searches for the reservations to expire
 */
@ConfigurationProperties("rentporto.reservation.expiry")
record ReservationExpiryProperties(@DefaultValue("30s") Duration pollInterval) {
}
