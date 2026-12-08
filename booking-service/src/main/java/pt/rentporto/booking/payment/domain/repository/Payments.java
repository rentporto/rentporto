package pt.rentporto.booking.payment.domain.repository;

import java.util.Optional;
import java.util.UUID;
import pt.rentporto.booking.payment.domain.model.Payment;

/**
 * Payments of the reservations.
 */
public interface Payments {

    /**
     * Stores a new prepayment, unless the reservation already has one, also when two requests try at the same time.
     *
     * @param payment the prepayment, {@code PENDING}
     * @return {@code true} if it was stored; {@code false} if the reservation already had a prepayment
     */
    boolean addPrepaymentIfAbsent(Payment payment);

    /**
     * Reads a payment and locks it until the end of the transaction.
     *
     * @param id payment identifier
     * @return the payment, if it exists
     */
    Optional<Payment> lock(UUID id);

    /**
     * The prepayment of a reservation.
     *
     * @param reservationId reservation
     * @return its prepayment, if it was requested
     */
    Optional<Payment> prepaymentOf(UUID reservationId);
}
