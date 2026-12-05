package pt.rentporto.booking.reservation.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi.BookableQuote;
import pt.rentporto.booking.reservation.application.model.event.ReservationPaymentRequested;
import pt.rentporto.booking.reservation.domain.exception.BeyondBookingHorizonException;
import pt.rentporto.booking.reservation.domain.exception.IdempotencyKeyTakenException;
import pt.rentporto.booking.reservation.domain.exception.NoAvailabilityException;
import pt.rentporto.booking.reservation.domain.exception.QuoteAlreadyUsedException;
import pt.rentporto.booking.reservation.domain.model.BookedQuote;
import pt.rentporto.booking.reservation.domain.model.BookingPeriod;
import pt.rentporto.booking.reservation.domain.model.CapacityUsage;
import pt.rentporto.booking.reservation.domain.model.CapacityView;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.model.StationCategory;
import pt.rentporto.booking.reservation.domain.repository.CapacityUsages;
import pt.rentporto.booking.reservation.domain.repository.CapacityViews;
import pt.rentporto.booking.reservation.domain.repository.Reservations;

/**
 * Starts the booking saga (ADR-06, ADR-34). The quote and the driver are checked first, outside any transaction, so
 * no lock waits for the customer-service. Then, in one transaction, the capacity of the station and category is
 * locked, the days the reservation takes up at its pick-up station are locked in ascending order
 * ({@code SELECT … FOR UPDATE}), each must have a vehicle free, the reservation is created in {@code PENDING_PAYMENT}
 * and {@link ReservationPaymentRequested} is recorded in the event publication registry. Two requests for the last
 * vehicle are never both accepted. A one-way reservation takes up its pick-up station from the day of the pick-up on
 * (ADR-35).
 */
@Service
public class ReservationBooking {

    private final DriverEligibility eligibility;
    private final Reservations reservations;
    private final CapacityViews capacities;
    private final CapacityUsages usages;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;
    private final Clock clock;

    ReservationBooking(DriverEligibility eligibility, Reservations reservations, CapacityViews capacities,
            CapacityUsages usages, ApplicationEventPublisher events, TransactionTemplate transaction, Clock clock) {
        this.eligibility = eligibility;
        this.reservations = reservations;
        this.capacities = capacities;
        this.usages = usages;
        this.events = events;
        this.transaction = transaction;
        this.clock = clock;
    }

    /**
     * Books a quote and requests its payment. A request repeated with the same idempotency key gets the same
     * reservation, even after the quote has expired.
     *
     * @param customerId      customer who books, who is the driver
     * @param idempotencyKey  key of the request
     * @param quoteId         quote to book
     * @param paymentMethodId test card to charge (ADR-29)
     * @return the reservation; in {@code PENDING_PAYMENT} if it was created now
     * @throws BeyondBookingHorizonException if the pick-up is more than 90 days away
     * @throws QuoteAlreadyUsedException     if another reservation booked the quote
     * @throws NoAvailabilityException       if no vehicle of the category is free on one of the days
     */
    public Reservation book(UUID customerId, String idempotencyKey, UUID quoteId, String paymentMethodId) {
        Optional<Reservation> repeated = repeated(customerId, idempotencyKey);
        if (repeated.isPresent()) {
            return repeated.get();
        }
        BookableQuote quote = eligibility.check(customerId, quoteId);
        Instant now = clock.instant();
        Reservation.requireWithinHorizon(quote.pickupAt(), now);
        BookedQuote booked = new BookedQuote(quote.quoteId(), quote.categoryCode(), quote.pickupStation(),
                quote.returnStation(), new BookingPeriod(quote.pickupAt(), quote.returnAt()), quote.totalCents());
        try {
            return transaction.execute(status -> create(customerId, idempotencyKey, booked, paymentMethodId, now));
        } catch (IdempotencyKeyTakenException e) {
            return repeated(customerId, idempotencyKey).orElseThrow(() -> e);
        }
    }

    private Optional<Reservation> repeated(UUID customerId, String idempotencyKey) {
        return transaction.execute(status -> reservations.withIdempotencyKey(customerId, idempotencyKey));
    }

    private Reservation create(
            UUID customerId, String idempotencyKey, BookedQuote booked, String paymentMethodId, Instant now) {
        if (reservations.quoteBooked(booked.quoteId())) {
            throw new QuoteAlreadyUsedException(booked.quoteId());
        }
        StationCategory stationCategory = booked.stationCategory();
        int capacity = capacities.lock(stationCategory).map(CapacityView::capacity).orElse(0);
        List<LocalDate> days = booked.daysTakenUp(clock.getZone(), LocalDate.ofInstant(now, clock.getZone()));
        List<CapacityUsage> taken = booked.oneWay()
                ? usages.lockFrom(stationCategory, days.getFirst(), days.getLast())
                : usages.lock(stationCategory, days.getFirst(), days.getLast());
        for (CapacityUsage day : taken) {
            day.occupy(capacity);
        }
        Reservation reservation =
                Reservation.create(UUID.randomUUID(), customerId, idempotencyKey, booked, days, now);
        reservations.add(reservation);
        events.publishEvent(new ReservationPaymentRequested(
                reservation.id(), customerId, reservation.totalCents(), paymentMethodId));
        return reservation;
    }
}
