package pt.rentporto.booking.reservation.infrastructure.messaging;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.UUID;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi;
import pt.rentporto.booking.reservation.application.port.ReservationEvents;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.events.EventEnvelope;
import pt.rentporto.events.Money;
import pt.rentporto.events.RentalPeriod;
import pt.rentporto.events.reservation.ContractExtra;
import pt.rentporto.events.reservation.ContractTerms;
import pt.rentporto.events.reservation.ReservationCancelled;
import pt.rentporto.events.reservation.ReservationConfirmed;
import pt.rentporto.events.reservation.ReservationExpired;
import pt.rentporto.events.reservation.ReservationNoShow;
import pt.rentporto.events.topology.RoutingKeys;
import pt.rentporto.messaging.outbox.OutboxWriter;

/**
 * Writes the events of the reservations to the outbox, which publishes them to RabbitMQ after the commit (ADR-07). An
 * extra with several units goes once per unit, each with its price and cap, as the rental agreement charges them.
 */
@Component
class OutboxReservationEvents implements ReservationEvents {

    static final String PAYMENT_TIMEOUT = "PAYMENT_TIMEOUT";

    private final OutboxWriter outbox;
    private final Clock clock;

    OutboxReservationEvents(OutboxWriter outbox, Clock clock) {
        this.outbox = outbox;
        this.clock = clock;
    }

    @Override
    public void confirmed(Reservation reservation, PricingApi.Terms terms) {
        ReservationConfirmed event = new ReservationConfirmed(
                reservation.id(),
                reservation.customerId(),
                reservation.pickupStation(),
                reservation.returnStation(),
                reservation.categoryCode(),
                new RentalPeriod(reservation.pickupAt().atOffset(ZoneOffset.UTC),
                        reservation.returnAt().atOffset(ZoneOffset.UTC)),
                new ContractTerms(
                        Money.ofCents(terms.dailyRateCents()),
                        terms.extras().stream()
                                .flatMap(extra -> Collections.nCopies(extra.quantity(), new ContractExtra(extra.code(),
                                        Money.ofCents(extra.pricePerDayCents()), Money.ofCents(extra.capCents())))
                                        .stream())
                                .toList(),
                        terms.coverage(),
                        Money.ofCents(terms.excessCents()),
                        Money.ofCents(terms.depositCents()),
                        Money.ofCents(terms.fuelPricePerLitreCents()),
                        Money.ofCents(terms.refuellingFeeCents())),
                Money.ofCents(reservation.totalCents()));
        outbox.publish(RoutingKeys.RESERVATION_CONFIRMED, new EventEnvelope<>(UUID.randomUUID(),
                ReservationConfirmed.class.getSimpleName(), 1, clock.instant(), reservation.id().toString(), event));
    }

    @Override
    public void expired(Reservation reservation) {
        ReservationExpired event =
                new ReservationExpired(reservation.id(), reservation.customerId(), PAYMENT_TIMEOUT);
        outbox.publish(RoutingKeys.RESERVATION_EXPIRED, new EventEnvelope<>(UUID.randomUUID(),
                ReservationExpired.class.getSimpleName(), 1, clock.instant(), reservation.id().toString(), event));
    }

    @Override
    public void cancelled(Reservation reservation) {
        ReservationCancelled event = new ReservationCancelled(reservation.id(), reservation.customerId(),
                Money.ofCents(reservation.cancellationFeeCents()), Money.ofCents(reservation.refundCents()));
        outbox.publish(RoutingKeys.RESERVATION_CANCELLED, new EventEnvelope<>(UUID.randomUUID(),
                ReservationCancelled.class.getSimpleName(), 1, clock.instant(), reservation.id().toString(), event));
    }

    @Override
    public void noShow(Reservation reservation) {
        ReservationNoShow event = new ReservationNoShow(
                reservation.id(), reservation.customerId(), Money.ofCents(reservation.retainedCents()));
        outbox.publish(RoutingKeys.RESERVATION_NO_SHOW, new EventEnvelope<>(UUID.randomUUID(),
                ReservationNoShow.class.getSimpleName(), 1, clock.instant(), reservation.id().toString(), event));
    }
}
