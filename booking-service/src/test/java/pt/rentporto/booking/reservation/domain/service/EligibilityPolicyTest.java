package pt.rentporto.booking.reservation.domain.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import pt.rentporto.booking.reservation.domain.exception.DriverNotEligibleException;
import pt.rentporto.booking.reservation.domain.exception.QuoteDriverMismatchException;
import pt.rentporto.booking.reservation.domain.model.CategoryView;
import pt.rentporto.booking.reservation.domain.model.DriverAgeBand;
import pt.rentporto.booking.reservation.domain.model.DriverProfile;

/**
 * Who can book a category, on the pick-up date (RP-27).
 */
class EligibilityPolicyTest {

    private static final CategoryView ECONOMY = new CategoryView("ECMR", "Group B - Economy", 21, 2);
    private static final CategoryView PREMIUM = new CategoryView("PDAR", "Group P - Premium", 25, 3);
    private static final UUID QUOTE = UUID.randomUUID();

    @Test
    void aDriverWithTheAgeAndTheYearsOfLicenceOfTheCategoryCanBook() {
        assertThatCode(() -> EligibilityPolicy.check(
                ECONOMY, new DriverProfile(21, 2, true), QUOTE, DriverAgeBand.UNDER_25)).doesNotThrowAnyException();
        assertThatCode(() -> EligibilityPolicy.check(
                PREMIUM, new DriverProfile(25, 3, true), QUOTE, DriverAgeBand.STANDARD)).doesNotThrowAnyException();
    }

    @Test
    void aDriverUnder21OrWithLessThan2YearsOfLicenceCannotBook() {
        assertThatThrownBy(() -> EligibilityPolicy.check(
                ECONOMY, new DriverProfile(20, 2, true), QUOTE, DriverAgeBand.UNDER_25))
                .isInstanceOf(DriverNotEligibleException.class)
                .extracting("code").isEqualTo("DRIVER_NOT_ELIGIBLE");
        assertThatThrownBy(() -> EligibilityPolicy.check(
                ECONOMY, new DriverProfile(30, 1, true), QUOTE, DriverAgeBand.STANDARD))
                .isInstanceOf(DriverNotEligibleException.class);
    }

    @Test
    void aDriverUnder25CannotBookAPremiumCategory() {
        assertThatThrownBy(() -> EligibilityPolicy.check(
                PREMIUM, new DriverProfile(24, 5, true), QUOTE, DriverAgeBand.UNDER_25))
                .isInstanceOf(DriverNotEligibleException.class);
    }

    @Test
    void aDriverWhoseLicenceIsNotValidOnThePickUpDateCannotBook() {
        assertThatThrownBy(() -> EligibilityPolicy.check(
                ECONOMY, new DriverProfile(30, 10, false), QUOTE, DriverAgeBand.STANDARD))
                .isInstanceOf(DriverNotEligibleException.class);
    }

    @Test
    void theQuoteMustBePricedForTheRealAgeBand() {
        assertThatThrownBy(() -> EligibilityPolicy.check(
                ECONOMY, new DriverProfile(30, 10, true), QUOTE, DriverAgeBand.UNDER_25))
                .isInstanceOf(QuoteDriverMismatchException.class)
                .extracting("code").isEqualTo("QUOTE_DRIVER_MISMATCH");
        assertThatThrownBy(() -> EligibilityPolicy.check(
                ECONOMY, new DriverProfile(23, 3, true), QUOTE, DriverAgeBand.STANDARD))
                .isInstanceOf(QuoteDriverMismatchException.class);
    }
}
