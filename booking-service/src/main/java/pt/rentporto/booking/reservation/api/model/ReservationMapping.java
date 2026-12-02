package pt.rentporto.booking.reservation.api.model;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import pt.rentporto.booking.reservation.api.response.ReservationResponse;
import pt.rentporto.booking.reservation.domain.model.Reservation;
import pt.rentporto.events.Money;
import pt.rentporto.events.RentalPeriod;

/**
 * Translates the reservations of the domain into those of the API.
 */
public final class ReservationMapping {

    private ReservationMapping() {
    }

    public static ReservationResponse response(Reservation reservation) {
        boolean pending = reservation.status()
                == pt.rentporto.booking.reservation.domain.model.ReservationStatus.PENDING_PAYMENT;
        return new ReservationResponse(
                reservation.id(),
                ReservationStatus.valueOf(reservation.status().name()),
                reservation.customerId(),
                reservation.quoteId(),
                reservation.categoryCode(),
                reservation.pickupStation(),
                reservation.returnStation(),
                new RentalPeriod(utc(reservation.period().pickupAt()), utc(reservation.period().returnAt())),
                Money.ofCents(reservation.total().cents()),
                pending ? utc(reservation.paymentDeadline()) : null,
                null,
                null,
                utc(reservation.createdAt()));
    }

    public static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
