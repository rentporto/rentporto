package pt.rentporto.booking.payment.domain.model;

/**
 * What a payment is for.
 */
public enum PaymentType {
    /** The prepayment of a reservation, charged when it is booked. */
    PREPAYMENT,
    /** All or part of a prepayment given back. */
    REFUND,
    /** The security deposit of a rental, held on the card of the prepayment at pick-up, not debited. */
    DEPOSIT
}
