package pt.rentporto.booking.payment.api.model;

/**
 * What a payment is for.
 */
public enum PaymentType {
    /** The prepayment of the reservation, charged when it is booked. */
    PREPAYMENT,
    /** The security deposit held at pick-up; nothing is debited. */
    DEPOSIT,
    /** What is due at the return, captured from the deposit. */
    CAPTURE,
    /** What is due at the return above the deposit, charged to the same card. */
    EXTRA_CHARGE,
    /** All or part of the prepayment given back. */
    REFUND
}
