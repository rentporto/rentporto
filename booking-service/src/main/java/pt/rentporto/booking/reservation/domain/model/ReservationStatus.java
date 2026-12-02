package pt.rentporto.booking.reservation.domain.model;

/**
 * State of a reservation, which is also the state of the booking saga (ADR-06).
 */
public enum ReservationStatus {
    /** Booked; waiting for the prepayment. */
    PENDING_PAYMENT,
    /** Paid; the vehicle is guaranteed. */
    CONFIRMED,
    /** The prepayment was refused. */
    PAYMENT_FAILED,
    /** Not paid within 15 minutes. */
    EXPIRED,
    /** Cancelled by the customer or an agent. */
    CANCELLED,
    /** The customer did not pick up the vehicle. */
    NO_SHOW,
    /** The vehicle was picked up. */
    FULFILLED;
}
