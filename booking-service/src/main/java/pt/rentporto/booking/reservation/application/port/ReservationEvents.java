package pt.rentporto.booking.reservation.application.port;

import pt.rentporto.booking.reservation.domain.model.Reservation;

/**
 * Events of the reservation saga (ADR-06).
 */
public interface ReservationEvents {

    /**
     * Asks the payment module to charge the prepayment of a new reservation, in the transaction that creates it; the
     * payment module handles it after the commit (ADR-31).
     *
     * @param reservation     reservation in {@code PENDING_PAYMENT}
     * @param paymentMethodId test card to charge (ADR-29)
     */
    void paymentRequested(Reservation reservation, String paymentMethodId);
}
