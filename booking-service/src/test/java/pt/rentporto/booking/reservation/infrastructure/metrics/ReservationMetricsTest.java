package pt.rentporto.booking.reservation.infrastructure.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.reservation.domain.model.BookedQuote;
import pt.rentporto.booking.reservation.domain.model.BookingPeriod;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.booking.reservation.domain.model.ReservationStatus;
import pt.rentporto.booking.reservation.domain.repository.Reservations;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;

/**
 * The metric of the RentPorto dashboard with the reservations in each state.
 */
@BookingServiceTest
class ReservationMetricsTest {

    private static final String STATION = "BGC";

    @Autowired
    private MeterRegistry registry;

    @Autowired
    private Reservations reservations;

    @Autowired
    private TransactionTemplate transaction;

    @Test
    void eachStateCountsItsReservations() {
        Map<ReservationStatus, Double> before = reservationsByStatus();

        store(reservation -> reservation.confirm(UUID.randomUUID()));
        store(Reservation::paymentFailed);
        store(Reservation::paymentFailed);

        Map<ReservationStatus, Double> after = reservationsByStatus();
        assertThat(after.get(ReservationStatus.CONFIRMED) - before.get(ReservationStatus.CONFIRMED)).isEqualTo(1);
        assertThat(after.get(ReservationStatus.PAYMENT_FAILED) - before.get(ReservationStatus.PAYMENT_FAILED))
                .isEqualTo(2);
        assertThat(after.get(ReservationStatus.FULFILLED)).isEqualTo(before.get(ReservationStatus.FULFILLED));
    }

    private void store(Consumer<Reservation> outcome) {
        Instant pickup = Instant.now().plus(40, ChronoUnit.DAYS);
        BookedQuote quote = new BookedQuote(UUID.randomUUID(), CategoryCodes.unique(), STATION, STATION,
                new BookingPeriod(pickup, pickup.plus(3, ChronoUnit.DAYS)), 30000);
        Reservation reservation = Reservation.create(UUID.randomUUID(), UUID.randomUUID(), "key", quote,
                List.of(LocalDate.now().plusDays(40), LocalDate.now().plusDays(43)), Instant.now());
        outcome.accept(reservation);
        transaction.executeWithoutResult(status -> reservations.add(reservation));
    }

    private Map<ReservationStatus, Double> reservationsByStatus() {
        Map<ReservationStatus, Double> counts = new EnumMap<>(ReservationStatus.class);
        for (ReservationStatus status : ReservationStatus.values()) {
            counts.put(status,
                    registry.get(ReservationMetrics.RESERVATIONS).tag("status", status.name()).gauge().value());
        }
        return counts;
    }
}
