package pt.rentporto.booking.reservation.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import pt.rentporto.booking.reservation.domain.model.CategoryAvailability;
import pt.rentporto.booking.reservation.domain.model.CategoryView;

class AvailabilityRulesTest {

    private static final CategoryView ECONOMY =
            CategoryView.of("ECMR", "Group B - Economy", 21, 2, Instant.parse("2027-01-01T10:00:00Z"));
    private static final LocalDate FIRST = LocalDate.of(2027, 7, 1);
    private static final List<LocalDate> DAYS = List.of(FIRST, FIRST.plusDays(1), FIRST.plusDays(2));

    @Test
    void theAvailabilityIsTheLowestAcrossTheDaysOfThePeriod() {
        CategoryAvailability availability =
                AvailabilityRules.of(ECONOMY, 5, DAYS, Map.of(FIRST, 1, FIRST.plusDays(1), 3));

        assertThat(availability.available()).isEqualTo(2);
        assertThat(availability.isAvailable()).isTrue();
    }

    @Test
    void withoutReservationsTheWholeCapacityIsAvailable() {
        assertThat(AvailabilityRules.of(ECONOMY, 4, DAYS, Map.of()).available()).isEqualTo(4);
    }

    @Test
    void aCategoryWithNoVehicleFreeOnOneOfTheDaysIsUnavailable() {
        CategoryAvailability full = AvailabilityRules.of(ECONOMY, 2, DAYS, Map.of(FIRST.plusDays(2), 2));
        CategoryAvailability withoutCapacity = AvailabilityRules.of(ECONOMY, 0, DAYS, Map.of());

        assertThat(full.available()).isZero();
        assertThat(full.isAvailable()).isFalse();
        assertThat(withoutCapacity.isAvailable()).isFalse();
    }

    @Test
    void aCapacityThatDroppedBelowTheReservationsIsNotNegative() {
        assertThat(AvailabilityRules.of(ECONOMY, 1, DAYS, Map.of(FIRST, 3)).available()).isZero();
    }
}
