package pt.rentporto.booking.reservation.infrastructure.scheduling;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the no-show of the reservations not picked up.
 *
 * @param pollInterval delay between two searches for the reservations not picked up
 */
@ConfigurationProperties("rentporto.reservation.no-show")
record ReservationNoShowProperties(@DefaultValue("1m") Duration pollInterval) {
}
