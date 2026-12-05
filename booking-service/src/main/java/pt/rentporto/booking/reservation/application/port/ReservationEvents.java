package pt.rentporto.booking.reservation.application.port;

import pt.rentporto.booking.pricing.application.port.provided.PricingApi;
import pt.rentporto.booking.reservation.domain.model.Reservation;

/**
 * Events of the reservations for the other services, written to the outbox in the transaction of the state change
 * (ADR-07). Implemented in the infrastructure.
 */
public interface ReservationEvents {

    /**
     * Publishes {@code ReservationConfirmed} with the contract terms frozen at booking (ADR-09).
     *
     * @param reservation the reservation, {@code CONFIRMED}
     * @param terms       contract terms of the quote it booked
     */
    void confirmed(Reservation reservation, PricingApi.Terms terms);

    /**
     * Publishes {@code ReservationExpired}: the prepayment did not complete in time.
     *
     * @param reservation the reservation, {@code EXPIRED}
     */
    void expired(Reservation reservation);

    /**
     * Publishes {@code ReservationCancelled} with the fee kept and the amount refunded.
     *
     * @param reservation the reservation, {@code CANCELLED}
     */
    void cancelled(Reservation reservation);

    /**
     * Publishes {@code ReservationNoShow} with the amount kept.
     *
     * @param reservation the reservation, {@code NO_SHOW}
     */
    void noShow(Reservation reservation);
}
