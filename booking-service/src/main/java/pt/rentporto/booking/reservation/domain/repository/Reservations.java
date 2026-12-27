package pt.rentporto.booking.reservation.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import pt.rentporto.booking.reservation.domain.exception.IdempotencyKeyTakenException;
import pt.rentporto.booking.reservation.domain.exception.QuoteAlreadyUsedException;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.model.ReservationStatus;
import pt.rentporto.booking.reservation.domain.model.StationCategory;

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
     * Finds a reservation and locks it until the end of the transaction, so that two events of its saga are applied
     * one after the other.
     *
     * @param id reservation identifier
     * @return the reservation, if it exists
     */
    Optional<Reservation> lock(UUID id);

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
     * One-way reservations of a station and category whose vehicle was returned and whose occupation is still open.
     *
     * @param stationCategory pick-up station and category
     * @return the reservations
     */
    List<Reservation> returnedWithOpenOccupation(StationCategory stationCategory);

    /**
     * Reservations still waiting for their prepayment after their deadline, the oldest first.
     *
     * @param now   current instant
     * @param limit most to return
     * @return their identifiers
     */
    List<UUID> overdue(Instant now, int limit);

    /**
     * Confirmed reservations not picked up whose pick-up time is at or before an instant, the oldest first.
     *
     * @param pickupBefore latest pick-up time
     * @param limit        most to return
     * @return their identifiers
     */
    List<UUID> notPickedUp(Instant pickupBefore, int limit);

    /**
     * Reservations of a customer, the most recent first.
     *
     * @param customerId customer
     * @return their reservations
     */
    List<Reservation> ofCustomer(UUID customerId);

    /**
     * Confirmed reservations whose pick-up at a station falls in an interval, the earliest first.
     *
     * @param station code of the pick-up station
     * @param from    start of the interval, included
     * @param to      end of the interval, excluded
     * @return the reservations to pick up
     */
    List<Reservation> toPickUp(String station, Instant from, Instant to);

    /**
     * Counts the reservations in a state.
     *
     * @param status state
     * @return how many there are
     */
    long countIn(ReservationStatus status);

    /**
     * Stores a new reservation.
     *
     * @param reservation the reservation
     * @throws QuoteAlreadyUsedException    if another reservation booked the quote first
     * @throws IdempotencyKeyTakenException if the customer created another reservation with the same key first
     */
    void add(Reservation reservation);
}
