package pt.rentporto.booking.reservation.domain.model;

/**
 * State of a reservation; it is also the state of the booking saga (ADR-06).
 */
public enum ReservationStatus {
    PENDING_PAYMENT,
    CONFIRMED,
    PAYMENT_FAILED,
    EXPIRED,
    CANCELLED,
    NO_SHOW,
    FULFILLED
}
