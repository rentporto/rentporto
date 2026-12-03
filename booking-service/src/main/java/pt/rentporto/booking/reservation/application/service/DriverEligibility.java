package pt.rentporto.booking.reservation.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Service;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi.AgeBand;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi.BookableQuote;
import pt.rentporto.booking.reservation.application.port.DriverProfiles;
import pt.rentporto.booking.reservation.domain.exception.QuoteDriverMismatchException;
import pt.rentporto.booking.reservation.domain.exception.UnknownCategoryException;
import pt.rentporto.booking.reservation.domain.model.CategoryView;
import pt.rentporto.booking.reservation.domain.model.DriverProfile;
import pt.rentporto.booking.reservation.domain.repository.CategoryViews;
import pt.rentporto.booking.reservation.domain.service.EligibilityPolicy;

/**
 * Checks, before anything is booked, that the customer may drive the category of the quote on the day of the
 * pick-up, and that the quote was priced for the age of the driver, so that the counter never has to. The driver
 * profile comes from the customer-service; without it nothing is booked.
 */
@Service
public class DriverEligibility {

    private final PricingApi pricing;
    private final DriverProfiles profiles;
    private final CategoryViews categories;
    private final Clock clock;

    DriverEligibility(PricingApi pricing, DriverProfiles profiles, CategoryViews categories, Clock clock) {
        this.pricing = pricing;
        this.profiles = profiles;
        this.categories = categories;
        this.clock = clock;
    }

    /**
     * Checks the driver of a booking.
     *
     * @param customerId customer who books, who is the driver
     * @param quoteId    quote to book
     * @return the quote, still valid, for a driver who may drive its category
     * @throws pt.rentporto.booking.reservation.domain.exception.DriverNotEligibleException if the driver does not
     *         meet the requirements of the category
     * @throws QuoteDriverMismatchException if the quote was priced for another age band
     */
    public BookableQuote check(UUID customerId, UUID quoteId) {
        BookableQuote quote = pricing.bookableQuote(quoteId);
        CategoryView category = categories.withCode(quote.categoryCode())
                .orElseThrow(() -> new UnknownCategoryException(quote.categoryCode()));
        DriverProfile driver = profiles.on(customerId, LocalDate.ofInstant(quote.pickupAt(), clock.getZone()));
        EligibilityPolicy.check(driver, category);
        AgeBand ageBand = driver.isYoungDriver() ? AgeBand.UNDER_25 : AgeBand.STANDARD;
        if (ageBand != quote.driverAgeBand()) {
            throw new QuoteDriverMismatchException(quoteId);
        }
        return quote;
    }
}
