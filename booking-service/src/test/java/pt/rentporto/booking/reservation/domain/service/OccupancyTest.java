package pt.rentporto.booking.reservation.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import pt.rentporto.booking.reservation.domain.model.CapacityView;
import pt.rentporto.booking.reservation.domain.model.CapacityViewId;
import pt.rentporto.booking.reservation.domain.model.RentalPeriod;

/**
 * The days a reservation occupies its pick-up station and the availability on them (RP-26), at the stations' time
 * zone.
 */
class OccupancyTest {

    private static final LocalDate TODAY = LocalDate.parse("2027-02-01");
    private static final Instant NOW = Instant.parse("2027-02-01T10:00:00Z");

    @Test
    void aRoundTripOccupiesEveryDayOfItsPeriod() {
        RentalPeriod period = period("2027-02-10T10:00:00Z", "2027-02-12T09:00:00Z");

        assertThat(Occupancy.daysOccupied(period, false, TODAY)).containsExactly(
                LocalDate.parse("2027-02-10"), LocalDate.parse("2027-02-11"), LocalDate.parse("2027-02-12"));
    }

    @Test
    void theDaysAreThoseOfTheStations() {
        // 00:30 to 23:30 of 11 July in Lisbon, in summer time
        RentalPeriod period = period("2027-07-10T23:30:00Z", "2027-07-11T22:30:00Z");

        assertThat(Occupancy.daysOccupied(period, false, TODAY)).containsExactly(LocalDate.parse("2027-07-11"));
    }

    @Test
    void aOneWayRentalOccupiesItsPickUpStationUntilTheEndOfTheBookingHorizon() {
        List<LocalDate> days = Occupancy.daysOccupied(
                period("2027-02-10T10:00:00Z", "2027-02-12T09:00:00Z"), true, TODAY);

        assertThat(days.getFirst()).isEqualTo(LocalDate.parse("2027-02-10"));
        assertThat(days.getLast()).isEqualTo(TODAY.plusDays(90));
    }

    @Test
    void theAvailabilityIsTheLowestAcrossTheDays() {
        List<LocalDate> days = List.of(LocalDate.parse("2027-02-10"), LocalDate.parse("2027-02-11"));
        Map<LocalDate, CapacityView> kept = Map.of(
                days.get(0), day(days.get(0), 3),
                days.get(1), day(days.get(1), 1));

        assertThat(Occupancy.available(days, kept, 3)).isEqualTo(1);
    }

    @Test
    void aDayBeyondTheCapacityKeptHasTheLastCapacityPublishedAndNoCapacityMeansNone() {
        List<LocalDate> days = List.of(LocalDate.parse("2027-05-01"), LocalDate.parse("2027-05-02"));

        assertThat(Occupancy.available(days, Map.of(days.get(0), day(days.get(0), 2)), 4)).isEqualTo(2);
        assertThat(Occupancy.available(days, Map.of(), 4)).isEqualTo(4);
        assertThat(Occupancy.available(days, Map.of(), 0)).isZero();
    }

    @Test
    void aCapacityOlderThanTheOneTakenChangesNothing() {
        CapacityView day = day(LocalDate.parse("2027-02-10"), 3);

        assertThat(day.changeCapacity(5, NOW.minusSeconds(1))).isFalse();
        assertThat(day.capacity()).isEqualTo(3);
        assertThat(day.changeCapacity(5, NOW.plusSeconds(1))).isTrue();
        assertThat(day.availability()).isEqualTo(5);
    }

    private static CapacityView day(LocalDate day, int capacity) {
        return new CapacityView(new CapacityViewId("OPO", "CDMR", day), capacity, NOW);
    }

    private static RentalPeriod period(String pickupAt, String returnAt) {
        return new RentalPeriod(Instant.parse(pickupAt), Instant.parse(returnAt));
    }
}
