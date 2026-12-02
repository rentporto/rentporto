/**
 * Reservations bounded context. Availability, driver eligibility and the reservation saga (ADR-06).
 *
 * <p>Other modules use it only through its named interfaces; its tables live in the {@code reservation} schema (ADR-15).
 */
@ApplicationModule(displayName = "Reservations")
package pt.rentporto.booking.reservation;

import org.springframework.modulith.ApplicationModule;
