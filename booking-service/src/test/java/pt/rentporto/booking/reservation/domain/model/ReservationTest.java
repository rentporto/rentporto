package pt.rentporto.booking.reservation.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import pt.rentporto.booking.reservation.domain.exception.BeyondBookingHorizonException;
import pt.rentporto.booking.reservation.domain.exception.NoAvailabilityException;

class ReservationTest {

    private static final Instant NOW = Instant.parse("2027-01-10T10:00:00.123456789Z");

    @Test
    void aNewReservationWaitsFifteenMinutesForItsPrepayment() {
        BookedQuote quote = new BookedQuote(UUID.randomUUID(), "ECMR", "OPO", "OPO",
                new BookingPeriod(Instant.parse("2027-02-01T09:00:00Z"), Instant.parse("2027-02-04T09:00:00Z")),
                29028);
        List<LocalDate> days = List.of(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 4));

        Reservation reservation = Reservation.create(UUID.randomUUID(), UUID.randomUUID(), "key", quote, days, NOW);

        assertThat(reservation.status()).isEqualTo(ReservationStatus.PENDING_PAYMENT);
        assertThat(reservation.awaitsPayment()).isTrue();
        assertThat(reservation.createdAt()).isEqualTo(Instant.parse("2027-01-10T10:00:00.123456Z"));
        assertThat(reservation.paymentDeadline()).isEqualTo(Instant.parse("2027-01-10T10:15:00.123456Z"));
        assertThat(reservation.firstDay()).isEqualTo(LocalDate.of(2027, 2, 1));
        assertThat(reservation.lastDay()).isEqualTo(LocalDate.of(2027, 2, 4));
        assertThat(reservation.totalCents()).isEqualTo(29028);
    }

    @Test
    void aPickUpCanBeBookedUpTo90DaysAhead() {
        assertThatCode(() -> Reservation.requireWithinHorizon(NOW.plus(Duration.ofDays(90)), NOW))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> Reservation.requireWithinHorizon(NOW.plus(Duration.ofDays(90)).plusSeconds(1), NOW))
                .isInstanceOf(BeyondBookingHorizonException.class);
    }

    @Test
    void aDayTakesUpVehiclesUntilTheCapacityOfTheStation() {
        CapacityUsage day = CapacityUsage.of(new StationCategory("OPO", "ECMR"), LocalDate.of(2027, 2, 1), 1);

        day.occupy(2);

        assertThat(day.reserved()).isEqualTo(2);
        assertThatThrownBy(() -> day.occupy(2)).isInstanceOf(NoAvailabilityException.class);
        assertThat(day.reserved()).isEqualTo(2);
    }

    @Test
    void aReservationWaitingForItsPaymentIsConfirmedOrFailsOnlyOnce() {
        Reservation confirmed = reservation();
        Reservation failed = reservation();

        assertThat(confirmed.confirm()).isTrue();
        assertThat(confirmed.confirm()).isFalse();
        assertThat(confirmed.paymentFailed()).isFalse();
        assertThat(confirmed.status()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(confirmed.awaitsPayment()).isFalse();

        assertThat(failed.paymentFailed()).isTrue();
        assertThat(failed.paymentFailed()).isFalse();
        assertThat(failed.confirm()).isFalse();
        assertThat(failed.status()).isEqualTo(ReservationStatus.PAYMENT_FAILED);
    }

    @Test
    void theCapacityOfAReservationIsReleasedOnce() {
        Reservation reservation = reservation();

        assertThat(reservation.holdsCapacity()).isTrue();
        reservation.releaseCapacity(NOW);

        assertThat(reservation.holdsCapacity()).isFalse();
        assertThatThrownBy(() -> reservation.releaseCapacity(NOW)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aReservationNotPaidWithinFifteenMinutesExpiresOnce() {
        Reservation reservation = reservation();

        assertThat(reservation.expire(reservation.paymentDeadline().minusNanos(1000))).isFalse();
        assertThat(reservation.expire(reservation.paymentDeadline())).isTrue();
        assertThat(reservation.status()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(reservation.expire(reservation.paymentDeadline().plusSeconds(60))).isFalse();
        assertThat(reservation.confirm()).isFalse();
    }

    @Test
    void aConfirmedReservationDoesNotExpire() {
        Reservation reservation = reservation();
        reservation.confirm();

        assertThat(reservation.expire(reservation.paymentDeadline().plusSeconds(60))).isFalse();
        assertThat(reservation.status()).isEqualTo(ReservationStatus.CONFIRMED);
    }

    @Test
    void aPaymentAfterTheExpiryIsRefundedOnce() {
        Reservation pending = reservation();
        Reservation expired = reservation();
        expired.expire(expired.paymentDeadline());

        assertThat(pending.requestLateRefund(NOW)).isFalse();
        assertThat(expired.requestLateRefund(NOW)).isTrue();
        assertThat(expired.requestLateRefund(NOW)).isFalse();
    }

    private static Reservation reservation() {
        BookedQuote quote = new BookedQuote(UUID.randomUUID(), "ECMR", "OPO", "OPO",
                new BookingPeriod(Instant.parse("2027-02-01T09:00:00Z"), Instant.parse("2027-02-04T09:00:00Z")),
                29028);
        return Reservation.create(UUID.randomUUID(), UUID.randomUUID(), "key", quote,
                List.of(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 4)), NOW);
    }
}
