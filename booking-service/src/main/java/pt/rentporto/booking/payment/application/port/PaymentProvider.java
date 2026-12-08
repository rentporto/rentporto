package pt.rentporto.booking.payment.application.port;

import java.util.Objects;
import java.util.UUID;
import pt.rentporto.booking.payment.application.exception.PaymentProviderUnavailableException;

/**
 * Port to the payment provider (ADR-15, ADR-29, ADR-41). The rest of the payment module charges, holds, captures and
 * refunds only through it; the only adapter is the simulated provider, so a real provider would replace one class.
 *
 * <p>The card is the {@code paymentMethodId} of the reservation, given in every operation, and decides the answer.
 * The provider keeps no state: the amounts held, captured and refunded are kept by the payment module.
 */
public interface PaymentProvider {

    /**
     * Charges the prepayment of a reservation.
     *
     * @param card        test card of the reservation
     * @param reference   reservation charged
     * @param amountCents amount, in cents
     * @return approved with the reference of the charge, or declined with the reason
     * @throws PaymentProviderUnavailableException if the provider does not answer in time
     */
    Outcome charge(String card, UUID reference, long amountCents);

    /**
     * Holds the deposit on the card, without debiting it.
     *
     * @param card        test card of the reservation
     * @param reference   reservation whose vehicle is picked up
     * @param amountCents amount held, in cents
     * @return approved with the reference of the hold, or declined with the reason
     * @throws PaymentProviderUnavailableException if the provider does not answer in time
     */
    Outcome holdDeposit(String card, UUID reference, long amountCents);

    /**
     * Captures part of a deposit held, possibly nothing, and releases the rest.
     *
     * @param card          test card of the reservation
     * @param holdReference reference of the hold
     * @param amountCents   amount captured, in cents, at most the amount held
     * @return approved with the reference of the capture, or declined with the reason
     * @throws PaymentProviderUnavailableException if the provider does not answer in time
     */
    Outcome capture(String card, String holdReference, long amountCents);

    /**
     * Charges what is due above the deposit to the same card.
     *
     * @param card        test card of the reservation
     * @param reference   reservation whose rental is settled
     * @param amountCents amount above the deposit, in cents
     * @return approved with the reference of the charge, or declined with the reason; then it stays outstanding
     * @throws PaymentProviderUnavailableException if the provider does not answer in time
     */
    Outcome chargeAboveDeposit(String card, UUID reference, long amountCents);

    /**
     * Refunds a charge, fully or in part.
     *
     * @param card             test card of the reservation
     * @param paymentReference reference of the charge refunded
     * @param amountCents      amount refunded, in cents
     * @return approved with the reference of the refund, or declined with the reason
     * @throws PaymentProviderUnavailableException if the provider does not answer in time
     */
    Outcome refund(String card, String paymentReference, long amountCents);

    /**
     * Answer of the provider to an operation.
     *
     * @param approved      whether the operation was approved
     * @param reference     reference of the operation at the provider; set when approved
     * @param declineReason why it was declined; set when declined
     */
    record Outcome(boolean approved, String reference, DeclineReason declineReason) {

        public Outcome {
            if (approved == (reference == null) || approved == (declineReason != null)) {
                throw new IllegalArgumentException("an approved outcome has a reference, a declined one a reason");
            }
        }

        /**
         * An approved operation.
         *
         * @param reference reference of the operation at the provider
         * @return the outcome
         */
        public static Outcome approved(String reference) {
            return new Outcome(true, Objects.requireNonNull(reference, "reference"), null);
        }

        /**
         * A declined operation.
         *
         * @param reason why
         * @return the outcome
         */
        public static Outcome declined(DeclineReason reason) {
            return new Outcome(false, null, Objects.requireNonNull(reason, "reason"));
        }
    }

    /**
     * Why the provider declined an operation (ADR-29).
     */
    enum DeclineReason {
        /** The card declines the operation. */
        CARD_DECLINED,
        /** The card is not one of the test cards. */
        UNKNOWN_CARD
    }
}
