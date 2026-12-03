package pt.rentporto.booking.reservation.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import pt.rentporto.booking.reservation.domain.exception.InvalidPeriodException;

class BookingPeriodTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

    @Test
    void theDaysGoFromTheDayOfThePickUpToTheDayOfTheReturnBothIncluded() {
        BookingPeriod period = new BookingPeriod(
                Instant.parse("2027-07-01T09:00:00Z"), Instant.parse("2027-07-04T09:00:00Z"));

        assertThat(period.days(LISBON)).containsExactly(
                LocalDate.of(2027, 7, 1), LocalDate.of(2027, 7, 2), LocalDate.of(2027, 7, 3),
                LocalDate.of(2027, 7, 4));
    }

    @Test
    void theDaysAreThoseOfTheStationsAndAReturnAtMidnightEndsTheDayBefore() {
        // 23:30 UTC on 30 June is 00:30 on 1 July in Lisbon (summer time); midnight in Lisbon is 23:00 UTC
        BookingPeriod period = new BookingPeriod(
                Instant.parse("2027-06-30T23:30:00Z"), Instant.parse("2027-07-02T23:00:00Z"));

        assertThat(period.days(LISBON)).containsExactly(LocalDate.of(2027, 7, 1), LocalDate.of(2027, 7, 2));
    }

    @Test
    void aReturnThatIsNotAfterThePickUpIsRejected() {
        Instant pickup = Instant.parse("2027-07-01T09:00:00Z");

        assertThatThrownBy(() -> new BookingPeriod(pickup, pickup)).isInstanceOf(InvalidPeriodException.class);
    }
}
