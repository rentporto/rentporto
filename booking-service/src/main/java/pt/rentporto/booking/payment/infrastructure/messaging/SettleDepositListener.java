package pt.rentporto.booking.payment.infrastructure.messaging;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.payment.application.model.DepositSettlementRequested;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.payment.SettleDeposit;
import pt.rentporto.events.topology.CommandQueues;
import pt.rentporto.messaging.consumer.IdempotentConsumer;

/**
 * Receives {@code SettleDeposit} from the rental-service, once per message (ADR-45). The settlement calls the
 * provider, so it is not done here, in the transaction of the message: the request is recorded with it, and settled
 * once it is committed.
 */
@Component
class SettleDepositListener {

    private final IdempotentConsumer consumer;
    private final ApplicationEventPublisher events;

    SettleDepositListener(IdempotentConsumer consumer, ApplicationEventPublisher events) {
        this.consumer = consumer;
        this.events = events;
    }

    @RabbitListener(queues = CommandQueues.SETTLE_DEPOSIT)
    void on(EventEnvelope<SettleDeposit> message) {
        consumer.process(CommandQueues.SETTLE_DEPOSIT, message, settle -> events.publishEvent(
                new DepositSettlementRequested(
                        settle.rentalId(), settle.depositId(), settle.amountDue().amountCents())));
    }
}
