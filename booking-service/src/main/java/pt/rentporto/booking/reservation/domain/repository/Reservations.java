package pt.rentporto.booking.reservation.domain.repository;

import java.util.Optional;
import java.util.UUID;
import pt.rentporto.booking.reservation.domain.exception.DuplicateReservationException;
import pt.rentporto.booking.reservation.domain.exception.QuoteAlreadyUsedException;
import pt.rentporto.booking.reservation.domain.model.Reservation;

/**
 * Reservations.
 */
public interface Reservations {

    Optional<Reservation> withId(UUID reservationId);

    /**
     * The reservation a customer created with an idempotency key.
     *
     * @param customerId     customer
     * @param idempotencyKey key of the request
     * @return the reservation, if there is one
     */
    Optional<Reservation> withIdempotencyKey(UUID customerId, String idempotencyKey);

    /**
     * Tells whether a quote was already booked.
     *
     * @param quoteId quote
     * @return {@code true} if a reservation booked it
     */
    boolean quoteBooked(UUID quoteId);

    /**
     * Stores a new reservation.
     *
     * @param reservation the reservation
     * @throws QuoteAlreadyUsedException     if another reservation booked the quote
     * @throws DuplicateReservationException if the customer already used the idempotency key
     */
    void add(Reservation reservation);
}
