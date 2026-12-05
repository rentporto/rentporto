package pt.rentporto.booking.reservation.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OneWayOccupationTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 10);
    private static final Instant NOW = Instant.parse("2027-01-10T10:00:00Z");
    private static final BookingPeriod PERIOD =
            new BookingPeriod(Instant.parse("2027-02-01T09:00:00Z"), Instant.parse("2027-02-04T09:00:00Z"));

    @Test
    void aRoundTripTakesUpOnlyTheDaysOfItsPeriod() {
        BookedQuote quote = quote("OPO", "OPO", PERIOD);

        assertThat(quote.oneWay()).isFalse();
        assertThat(quote.daysTakenUp(LISBON, TODAY))
                .containsExactly(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 2), LocalDate.of(2027, 2, 3),
                        LocalDate.of(2027, 2, 4));
    }

    @Test
    void aOneWayRentalTakesUpThePickUpStationFromThePickUpDayToTheEndOfTheHorizon() {
        List<LocalDate> days = quote("OPO", "MAT", PERIOD).daysTakenUp(LISBON, TODAY);

        assertThat(days.getFirst()).isEqualTo(LocalDate.of(2027, 2, 1));
        assertThat(days.getLast()).isEqualTo(TODAY.plusDays(90));
        assertThat(days).hasSize(69);
    }

    @Test
    void aOneWayRentalThatEndsAfterTheHorizonTakesUpTheStationUntilItsReturn() {
        BookingPeriod late =
                new BookingPeriod(Instant.parse("2027-04-09T09:00:00Z"), Instant.parse("2027-04-20T09:00:00Z"));

        assertThat(quote("OPO", "MAT", late).daysTakenUp(LISBON, TODAY).getLast())
                .isEqualTo(LocalDate.of(2027, 4, 20));
    }

    @Test
    void theOccupationStopsCountingOnlyWithTheReturnAndACapacityPublishedAfterIt() {
        Reservation reservation = reservation("OPO", "MAT");
        Instant returnedAt = Instant.parse("2027-02-04T09:00:00Z");

        assertThat(reservation.holdsOpenOccupation()).isTrue();
        assertThat(reservation.releasableAfter(returnedAt.plusSeconds(60))).isFalse();
        assertThat(reservation.vehicleReturned(returnedAt)).isTrue();
        assertThat(reservation.vehicleReturned(returnedAt.plusSeconds(5))).isFalse();
        assertThat(reservation.releasableAfter(returnedAt.minusSeconds(1))).isFalse();
        assertThat(reservation.releasableAfter(returnedAt)).isTrue();

        reservation.releaseOccupation(returnedAt.plusSeconds(60));

        assertThat(reservation.holdsOpenOccupation()).isFalse();
        assertThat(reservation.releasableAfter(returnedAt.plusSeconds(120))).isFalse();
        assertThatThrownBy(() -> reservation.releaseOccupation(NOW)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aRoundTripHasNoOpenOccupationAndIgnoresItsReturn() {
        Reservation reservation = reservation("OPO", "OPO");

        assertThat(reservation.holdsOpenOccupation()).isFalse();
        assertThat(reservation.vehicleReturned(NOW)).isFalse();
    }

    @Test
    void aReleasedDayNeverGoesBelowZero() {
        CapacityUsage day = CapacityUsage.of(new StationCategory("OPO", "ECMR"), TODAY, 1);

        day.release();
        day.release();

        assertThat(day.reserved()).isZero();
    }

    private static Reservation reservation(String pickup, String ret) {
        BookedQuote quote = quote(pickup, ret, PERIOD);
        return Reservation.create(UUID.randomUUID(), UUID.randomUUID(), "key", quote,
                quote.daysTakenUp(LISBON, TODAY), NOW);
    }

    private static BookedQuote quote(String pickup, String ret, BookingPeriod period) {
        return new BookedQuote(UUID.randomUUID(), "ECMR", pickup, ret, period, 10000);
    }
}
