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
}
