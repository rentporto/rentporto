package pt.rentporto.booking.reservation.domain.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import pt.rentporto.booking.reservation.domain.exception.DriverNotEligibleException;
import pt.rentporto.booking.reservation.domain.model.CategoryView;
import pt.rentporto.booking.reservation.domain.model.DriverProfile;

class EligibilityPolicyTest {

    private static final Instant NOW = Instant.parse("2027-01-01T10:00:00Z");
    private static final CategoryView ECONOMY = CategoryView.of("ECMR", "Group B - Economy", 18, 1, NOW);
    private static final CategoryView PREMIUM = CategoryView.of("PDAR", "Group E - Premium", 25, 2, NOW);

    @Test
    void aDriverOf21WithTwoYearsOfLicenceMayDriveAnyCategoryWithoutHigherRequirements() {
        assertThatCode(() -> EligibilityPolicy.check(new DriverProfile(21, 2, true), ECONOMY))
                .doesNotThrowAnyException();
    }

    @Test
    void aDriverUnder21OrWithLessThanTwoYearsOfLicenceIsNotEligibleEvenIfTheCategoryAsksForLess() {
        assertThatThrownBy(() -> EligibilityPolicy.check(new DriverProfile(20, 3, true), ECONOMY))
                .isInstanceOf(DriverNotEligibleException.class)
                .hasMessageContaining("at least 21");
        assertThatThrownBy(() -> EligibilityPolicy.check(new DriverProfile(30, 1, true), ECONOMY))
                .isInstanceOf(DriverNotEligibleException.class)
                .hasMessageContaining("at least 2 years");
    }

    @Test
    void aPremiumCategoryAsksForADriverOf25() {
        assertThatThrownBy(() -> EligibilityPolicy.check(new DriverProfile(24, 5, true), PREMIUM))
                .isInstanceOf(DriverNotEligibleException.class)
                .hasMessageContaining("at least 25");
        assertThatCode(() -> EligibilityPolicy.check(new DriverProfile(25, 2, true), PREMIUM))
                .doesNotThrowAnyException();
    }

    @Test
    void aDriverWithALicenceThatIsNotValidOnTheDayOfThePickUpIsNotEligible() {
        assertThatThrownBy(() -> EligibilityPolicy.check(new DriverProfile(40, 20, false), ECONOMY))
                .isInstanceOf(DriverNotEligibleException.class)
                .hasMessageContaining("not valid");
    }
}
