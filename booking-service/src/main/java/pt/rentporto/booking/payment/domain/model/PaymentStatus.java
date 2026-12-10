package pt.rentporto.booking.payment.domain.model;

/**
 * State of a payment.
 */
public enum PaymentStatus {
    /** Sent to the provider, with no answer yet. */
    PENDING,
    /** Approved by the provider; for a deposit, the amount is held on the card. */
    SUCCEEDED,
    /** Declined by the provider, or the provider did not answer. */
    FAILED
}
