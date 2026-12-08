package pt.rentporto.booking.payment.domain.model;

/**
 * State of a payment.
 */
public enum PaymentStatus {
    /** Sent to the provider, with no answer yet. */
    PENDING,
    /** Approved by the provider. */
    SUCCEEDED,
    /** Declined by the provider, or the provider did not answer. */
    FAILED
}
