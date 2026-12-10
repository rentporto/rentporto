package pt.rentporto.booking.payment.application.port;

import pt.rentporto.booking.payment.domain.model.Payment;

/**
 * Messages of the payment module for the other services, written to the outbox in the transaction of the state change
 * (ADR-07). Implemented in the infrastructure.
 */
public interface PaymentMessages {

    /**
     * Publishes {@code PaymentFailed} on {@code payment.failed}, for the email to the customer.
     *
     * @param payment the prepayment, {@code FAILED}
     */
    void failed(Payment payment);

    /**
     * Publishes {@code PaymentRefunded} on {@code payment.refunded}, for the email to the customer.
     *
     * @param refund the refund, {@code SUCCEEDED}
     */
    void refunded(Payment refund);

    /**
     * Publishes {@code DepositSettled} on {@code payment.deposit-settled}, for the rental-service to close the
     * agreement.
     *
     * @param deposit     the deposit settled
     * @param captured    amount captured from the deposit and charged above it, in cents
     * @param released    part of the deposit released, in cents
     * @param outstanding amount still owed because the provider declined it, in cents
     */
    void depositSettled(Payment deposit, long captured, long released, long outstanding);
}
