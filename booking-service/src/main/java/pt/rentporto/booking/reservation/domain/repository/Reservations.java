package pt.rentporto.booking.reservation.domain.repository;

import java.util.Optional;
import java.util.UUID;
import pt.rentporto.booking.reservation.domain.exception.IdempotencyKeyTakenException;
import pt.rentporto.booking.reservation.domain.exception.QuoteAlreadyUsedException;
import pt.rentporto.booking.reservation.domain.model.Reservation;

/**
 * Reservations. Implemented in the infrastructure.
 */
public interface Reservations {

    /**
     * Finds a reservation.
     *
     * @param id reservation identifier
     * @return the reservation, if it exists
     */
    Optional<Reservation> withId(UUID id);

    /**
     * Finds the reservation a customer created with an idempotency key.
     *
     * @param customerId     customer who booked
     * @param idempotencyKey key of the request
     * @return the reservation, if the key was used
     */
    Optional<Reservation> withIdempotencyKey(UUID customerId, String idempotencyKey);

    /**
     * Tells whether a quote was already booked.
     *
     * @param quoteId quote identifier
     * @return {@code true} if a reservation booked it
     */
    boolean quoteBooked(UUID quoteId);

    /**
     * Stores a new reservation.
     *
     * @param reservation the reservation
     * @throws QuoteAlreadyUsedException    if another reservation booked the quote first
     * @throws IdempotencyKeyTakenException if the customer created another reservation with the same key first
     */
    void add(Reservation reservation);
}
