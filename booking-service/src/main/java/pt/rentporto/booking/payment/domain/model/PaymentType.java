package pt.rentporto.booking.payment.domain.model;

/**
 * What a payment is for.
 */
public enum PaymentType {
    /** The prepayment of a reservation, charged when it is booked. */
    PREPAYMENT,
    /** All or part of a prepayment given back. */
    REFUND
}
