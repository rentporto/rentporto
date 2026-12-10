package pt.rentporto.booking.payment.domain.repository;

import java.util.List;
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

    /**
     * Stores a new refund, unless its prepayment already has one, also when two requests try at the same time.
     *
     * @param refund the refund, {@code PENDING}
     * @return {@code true} if it was stored; {@code false} if the prepayment already had a refund
     */
    boolean addRefundIfAbsent(Payment refund);

    /**
     * Reads a payment.
     *
     * @param id payment identifier
     * @return the payment, if it exists
     */
    Optional<Payment> withId(UUID id);

    /**
     * The refund of a prepayment, locked until the end of the transaction.
     *
     * @param prepaymentId prepayment
     * @return its refund, if it was requested
     */
    Optional<Payment> lockRefundOf(UUID prepaymentId);

    /**
     * Stores a new deposit, unless its reservation already has one with the same idempotency key, also when two
     * requests try at the same time. A deposit without a key is always stored.
     *
     * @param deposit the deposit, {@code PENDING}
     * @return {@code true} if it was stored; {@code false} if the key was already used
     */
    boolean addDepositIfAbsent(Payment deposit);

    /**
     * The deposit of a reservation with an idempotency key, locked until the end of the transaction.
     *
     * @param reservationId  reservation
     * @param idempotencyKey key of the request
     * @return the deposit, if one was requested with that key
     */
    Optional<Payment> lockDeposit(UUID reservationId, String idempotencyKey);

    /**
     * Stores a new capture or charge above a deposit, unless the deposit already has one of that type, also when two
     * requests try at the same time.
     *
     * @param settlement the capture or the charge, {@code PENDING}
     * @return {@code true} if it was stored; {@code false} if the deposit already had one
     */
    boolean addSettlementIfAbsent(Payment settlement);

    /**
     * The capture and the charge above a deposit, locked until the end of the transaction.
     *
     * @param depositId deposit
     * @return those requested, the capture first
     */
    List<Payment> lockSettlementsOf(UUID depositId);

    /**
     * The payments of a reservation, of every type and state, the oldest first.
     *
     * @param reservationId reservation
     * @return its payments
     */
    List<Payment> ofReservation(UUID reservationId);
}
