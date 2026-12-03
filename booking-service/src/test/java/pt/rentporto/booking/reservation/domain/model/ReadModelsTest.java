package pt.rentporto.booking.reservation.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class ReadModelsTest {

    private static final Instant NOW = Instant.parse("2027-01-01T10:00:00Z");

    @Test
    void aCategoryTakesTheLatestChangeOfTheFleetAndIgnoresOneThatArrivesLate() {
        CategoryView view = CategoryView.of("ECMR", "Group B - Economy", 21, 2, NOW);

        assertThat(view.change("Group B", 18, 1, NOW.minusSeconds(1))).isFalse();
        assertThat(view.change("Group B - Economy", 23, 3, NOW.plusSeconds(1))).isTrue();

        assertThat(view.name()).isEqualTo("Group B - Economy");
        assertThat(view.minimumAge()).isEqualTo(23);
        assertThat(view.minimumLicenseYears()).isEqualTo(3);
    }

    @Test
    void aCapacityReplacesThePreviousOneAndIgnoresOneThatArrivesLate() {
        CapacityView view = CapacityView.of(new StationCategory("OPO", "ECMR"), 3, NOW);

        assertThat(view.change(1, NOW.minusSeconds(1))).isFalse();
        assertThat(view.capacity()).isEqualTo(3);
        assertThat(view.change(0, NOW.plusSeconds(1))).isTrue();
        assertThat(view.capacity()).isZero();
    }
}
