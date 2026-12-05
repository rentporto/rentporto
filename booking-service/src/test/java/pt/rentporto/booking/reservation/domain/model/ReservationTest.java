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
import pt.rentporto.booking.reservation.domain.exception.ReservationNotCancellableException;

class ReservationTest {

    private static final Instant NOW = Instant.parse("2027-01-10T10:00:00.123456789Z");
    private static final Instant PICKUP = Instant.parse("2027-02-01T09:00:00Z");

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

        assertThat(confirmed.confirm(UUID.randomUUID())).isTrue();
        assertThat(confirmed.confirm(UUID.randomUUID())).isFalse();
        assertThat(confirmed.paymentFailed()).isFalse();
        assertThat(confirmed.status()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(confirmed.awaitsPayment()).isFalse();

        assertThat(failed.paymentFailed()).isTrue();
        assertThat(failed.paymentFailed()).isFalse();
        assertThat(failed.confirm(UUID.randomUUID())).isFalse();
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
        assertThat(reservation.confirm(UUID.randomUUID())).isFalse();
    }

    @Test
    void aConfirmedReservationDoesNotExpire() {
        Reservation reservation = reservation();
        reservation.confirm(UUID.randomUUID());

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

    @Test
    void aCancellationUpToFortyEightHoursBeforeThePickUpRefundsTheTotal() {
        Reservation reservation = confirmed();
        UUID payment = reservation.paymentId();

        reservation.cancel(PICKUP.minus(Duration.ofHours(48)), 9676, "  Plans changed  ");

        assertThat(reservation.status()).isEqualTo(ReservationStatus.CANCELLED);
        assertThat(reservation.cancellationFeeCents()).isZero();
        assertThat(reservation.refundCents()).isEqualTo(29028);
        assertThat(reservation.cancellationReason()).isEqualTo("Plans changed");
        assertThat(reservation.paymentId()).isEqualTo(payment);
    }

    @Test
    void aCancellationLessThanFortyEightHoursBeforeThePickUpKeepsOneDay() {
        Reservation reservation = confirmed();

        reservation.cancel(PICKUP.minus(Duration.ofHours(48)).plusNanos(1000), 9676, null);

        assertThat(reservation.status()).isEqualTo(ReservationStatus.CANCELLED);
        assertThat(reservation.cancellationFeeCents()).isEqualTo(9676);
        assertThat(reservation.refundCents()).isEqualTo(29028 - 9676);
        assertThat(reservation.cancellationReason()).isNull();
    }

    @Test
    void aLateCancellationKeepsAtMostTheTotal() {
        Reservation reservation = confirmed();

        reservation.cancel(PICKUP.minusSeconds(60), 40000, null);

        assertThat(reservation.cancellationFeeCents()).isEqualTo(29028);
        assertThat(reservation.refundCents()).isZero();
    }

    @Test
    void onlyAConfirmedReservationBeforeItsPickUpCanBeCancelled() {
        Reservation pending = reservation();
        Reservation expired = reservation();
        expired.expire(expired.paymentDeadline());
        Reservation cancelled = confirmed();
        cancelled.cancel(NOW, 9676, null);
        Reservation pickUpCame = confirmed();

        for (Reservation reservation : List.of(pending, expired, cancelled)) {
            assertThatThrownBy(() -> reservation.cancel(NOW, 9676, null))
                    .isInstanceOf(ReservationNotCancellableException.class)
                    .hasFieldOrPropertyWithValue("code", "RESERVATION_NOT_CANCELLABLE");
        }
        assertThatThrownBy(() -> pickUpCame.cancel(PICKUP, 9676, null))
                .isInstanceOf(ReservationNotCancellableException.class);
        assertThat(pickUpCame.status()).isEqualTo(ReservationStatus.CONFIRMED);
    }

    @Test
    void aConfirmedReservationIsFulfilledOnceWhenItsVehicleIsPickedUp() {
        Reservation pending = reservation();
        Reservation reservation = confirmed();

        assertThat(pending.fulfil(PICKUP)).isFalse();
        assertThat(reservation.fulfil(PICKUP.plusNanos(1500))).isTrue();
        assertThat(reservation.status()).isEqualTo(ReservationStatus.FULFILLED);
        assertThat(reservation.pickedUpAt()).isEqualTo(PICKUP.plusNanos(1000));
        assertThat(reservation.fulfil(PICKUP)).isFalse();
        assertThatThrownBy(() -> reservation.cancel(NOW, 9676, null))
                .isInstanceOf(ReservationNotCancellableException.class);
    }

    @Test
    void aConfirmedReservationNotPickedUpTwoHoursAfterItsTimeIsANoShowKeepingOneDay() {
        Reservation reservation = confirmed();

        assertThat(reservation.noShowAt(PICKUP.plus(Duration.ofHours(2)).minusNanos(1000))).isFalse();
        assertThat(reservation.noShowAt(PICKUP.plus(Duration.ofHours(2)))).isTrue();
        reservation.markNoShow(PICKUP.plus(Duration.ofHours(2)), 9676);

        assertThat(reservation.status()).isEqualTo(ReservationStatus.NO_SHOW);
        assertThat(reservation.retainedCents()).isEqualTo(9676);
        assertThat(reservation.refundCents()).isEqualTo(29028 - 9676);
        assertThat(reservation.noShowAt(PICKUP.plus(Duration.ofHours(3)))).isFalse();
    }

    @Test
    void aNoShowKeepsAtMostTheTotal() {
        Reservation reservation = confirmed();

        reservation.markNoShow(PICKUP.plus(Duration.ofHours(3)), 40000);

        assertThat(reservation.retainedCents()).isEqualTo(29028);
        assertThat(reservation.refundCents()).isZero();
    }

    @Test
    void onlyAConfirmedReservationCanBeANoShow() {
        Reservation fulfilled = confirmed();
        fulfilled.fulfil(PICKUP);
        Reservation cancelled = confirmed();
        cancelled.cancel(NOW, 9676, null);
        Instant late = PICKUP.plus(Duration.ofHours(3));

        for (Reservation reservation : List.of(reservation(), fulfilled, cancelled)) {
            assertThat(reservation.noShowAt(late)).isFalse();
            assertThatThrownBy(() -> reservation.markNoShow(late, 9676)).isInstanceOf(IllegalStateException.class);
        }
    }

    private static Reservation confirmed() {
        Reservation reservation = reservation();
        reservation.confirm(UUID.randomUUID());
        return reservation;
    }

    private static Reservation reservation() {
        BookedQuote quote = new BookedQuote(UUID.randomUUID(), "ECMR", "OPO", "OPO",
                new BookingPeriod(Instant.parse("2027-02-01T09:00:00Z"), Instant.parse("2027-02-04T09:00:00Z")),
                29028);
        return Reservation.create(UUID.randomUUID(), UUID.randomUUID(), "key", quote,
                List.of(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 4)), NOW);
    }
}
