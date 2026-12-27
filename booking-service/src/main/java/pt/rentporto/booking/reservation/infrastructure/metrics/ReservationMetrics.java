package pt.rentporto.booking.reservation.infrastructure.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.stereotype.Component;
import pt.rentporto.booking.reservation.domain.model.ReservationStatus;
import pt.rentporto.booking.reservation.domain.repository.Reservations;

/**
 * The reservations in each state, for the RentPorto dashboard of Grafana (ADR-26). Each gauge counts in the database
 * when Prometheus reads it, so every replica reports the total of the service.
 */
@Component
class ReservationMetrics implements MeterBinder {

    static final String RESERVATIONS = "rentporto.booking.reservations";

    private final Reservations reservations;

    ReservationMetrics(Reservations reservations) {
        this.reservations = reservations;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        for (ReservationStatus status : ReservationStatus.values()) {
            Gauge.builder(RESERVATIONS, reservations, stored -> stored.countIn(status))
                    .description("Reservations in each state")
                    .tag("status", status.name())
                    .register(registry);
        }
    }
}
