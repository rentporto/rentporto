package pt.rentporto.booking.reservation.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi.PricedQuote;
import pt.rentporto.booking.reservation.application.port.ReservationEvents;
import pt.rentporto.booking.reservation.domain.exception.BeyondBookingHorizonException;
import pt.rentporto.booking.reservation.domain.exception.DuplicateReservationException;
import pt.rentporto.booking.reservation.domain.exception.NoAvailabilityException;
import pt.rentporto.booking.reservation.domain.exception.QuoteAlreadyUsedException;
import pt.rentporto.booking.reservation.domain.model.CapacityView;
import pt.rentporto.booking.reservation.domain.model.CategoryView;
import pt.rentporto.booking.reservation.domain.model.ContractExtra;
import pt.rentporto.booking.reservation.domain.model.ContractTerms;
import pt.rentporto.booking.reservation.domain.model.DriverAgeBand;
import pt.rentporto.booking.reservation.domain.model.Money;
import pt.rentporto.booking.reservation.domain.model.Quote;
import pt.rentporto.booking.reservation.domain.model.RentalPeriod;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.repository.CapacityViews;
import pt.rentporto.booking.reservation.domain.repository.CategoryViews;
import pt.rentporto.booking.reservation.domain.repository.Reservations;
import pt.rentporto.booking.reservation.domain.service.Occupancy;

/**
 * Orchestrates the reservation saga; its state is the state of the {@link Reservation} (ADR-06).
 *
 * <p>Creation (Proposal §9.2): the quote must exist and not have expired, and the driver must be eligible for its
 * category on the pick-up date; both are checked before the transaction, so no lock waits for another service. Then,
 * in one transaction, the days of the {@code CapacityView} the reservation occupies are locked in ascending order
 * ({@code SELECT … FOR UPDATE}), each must have a vehicle available, the reservation is created in
 * {@code PENDING_PAYMENT} and {@code ReservationPaymentRequested} is recorded. Two requests for the last vehicle are
 * never both accepted (ADR-34).
 */
@Service
public class ReservationSaga {

    private final PricingApi pricing;
    private final DriverEligibility eligibility;
    private final CategoryViews categories;
    private final CapacityViews capacity;
    private final Reservations reservations;
    private final ReservationEvents events;
    private final Clock clock;
    private final TransactionTemplate transaction;

    ReservationSaga(PricingApi pricing, DriverEligibility eligibility, CategoryViews categories,
            CapacityViews capacity, Reservations reservations, ReservationEvents events, Clock clock,
            TransactionTemplate transaction) {
        this.pricing = pricing;
        this.eligibility = eligibility;
        this.categories = categories;
        this.capacity = capacity;
        this.reservations = reservations;
        this.events = events;
        this.clock = clock;
        this.transaction = transaction;
    }

    /**
     * Books a quote and starts the payment. A request repeated with the same idempotency key gets the same
     * reservation, even after the quote has expired.
     *
     * @param customerId      customer who books
     * @param quoteId         quote to book
     * @param paymentMethodId test card to charge
     * @param idempotencyKey  key of the request
     * @return the reservation; in {@code PENDING_PAYMENT} if it was created now
     * @throws BeyondBookingHorizonException if the pick-up is more than 90 days away
     * @throws NoAvailabilityException       if no vehicle of the category is available on one of the days
     * @throws QuoteAlreadyUsedException     if another reservation booked the quote
     */
    public Reservation create(UUID customerId, UUID quoteId, String paymentMethodId, String idempotencyKey) {
        Optional<Reservation> repeated = transaction.execute(
                status -> reservations.withIdempotencyKey(customerId, idempotencyKey));
        if (repeated.isPresent()) {
            return repeated.get();
        }
        Quote quote = quote(pricing.validQuote(quoteId));
        Instant now = clock.instant();
        if (quote.period().pickupAt().isAfter(now.plus(Duration.ofDays(Occupancy.BOOKING_HORIZON_DAYS)))) {
            throw new BeyondBookingHorizonException();
        }
        CategoryView category = transaction.execute(status -> categories.withCode(quote.categoryCode()))
                .orElseThrow(() -> new NoAvailabilityException(quote.pickupStation(), quote.categoryCode()));
        eligibility.check(customerId, category, quote.period().pickupDate(), quoteId, quote.driverAgeBand());
        try {
            return transaction.execute(status -> occupyAndCreate(customerId, quote, paymentMethodId, idempotencyKey,
                    now));
        } catch (DuplicateReservationException e) {
            return transaction.execute(status -> reservations.withIdempotencyKey(customerId, idempotencyKey))
                    .orElseThrow(() -> e);
        }
    }

    private Reservation occupyAndCreate(
            UUID customerId, Quote quote, String paymentMethodId, String idempotencyKey, Instant now) {
        if (reservations.quoteBooked(quote.quoteId())) {
            throw new QuoteAlreadyUsedException(quote.quoteId());
        }
        String station = quote.pickupStation();
        String category = quote.categoryCode();
        List<LocalDate> days = Occupancy.daysOccupied(
                quote.period(), quote.oneWay(), now.atZone(RentalPeriod.STATIONS_ZONE).toLocalDate());
        CapacityView published = capacity.last(station, category)
                .orElseThrow(() -> new NoAvailabilityException(station, category));
        capacity.keep(station, category, days.getFirst(), days.getLast(), published.capacity(),
                published.capacityChangedAt());
        List<CapacityView> locked = capacity.lock(station, category, days.getFirst(), days.getLast());
        if (locked.stream().anyMatch(day -> day.availability() < 1)) {
            throw new NoAvailabilityException(station, category);
        }
        locked.forEach(CapacityView::occupy);
        Reservation reservation = Reservation.create(UUID.randomUUID(), customerId, quote, days, now, idempotencyKey);
        reservations.add(reservation);
        events.paymentRequested(reservation, paymentMethodId);
        return reservation;
    }

    private static Quote quote(PricedQuote quote) {
        PricingApi.Terms terms = quote.terms();
        return new Quote(
                quote.quoteId(),
                quote.categoryCode(),
                quote.pickupStation(),
                quote.returnStation(),
                new RentalPeriod(quote.pickupAt(), quote.returnAt()),
                DriverAgeBand.valueOf(quote.driverAgeBand()),
                Money.ofCents(quote.totalCents()),
                new ContractTerms(
                        Money.ofCents(terms.dailyRateCents()),
                        terms.extras().stream()
                                .map(extra -> new ContractExtra(extra.code(), Money.ofCents(extra.pricePerDayCents()),
                                        Money.ofCents(extra.capCents())))
                                .toList(),
                        terms.coverage(),
                        Money.ofCents(terms.excessCents()),
                        Money.ofCents(terms.depositCents()),
                        Money.ofCents(terms.fuelPricePerLitreCents()),
                        Money.ofCents(terms.refuellingFeeCents())));
    }
}
