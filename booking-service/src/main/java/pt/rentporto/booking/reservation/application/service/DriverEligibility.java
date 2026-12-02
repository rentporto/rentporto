package pt.rentporto.booking.reservation.application.service;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Service;
import pt.rentporto.booking.reservation.application.port.DriverProfiles;
import pt.rentporto.booking.reservation.domain.model.CategoryView;
import pt.rentporto.booking.reservation.domain.model.DriverAgeBand;
import pt.rentporto.booking.reservation.domain.service.EligibilityPolicy;

/**
 * Checks the driver of a booking: asks the customer-service for the driver profile on the pick-up date and applies
 * the {@link EligibilityPolicy}. It runs outside any transaction, so no lock waits for the customer-service.
 */
@Service
public class DriverEligibility {

    private final DriverProfiles driverProfiles;

    DriverEligibility(DriverProfiles driverProfiles) {
        this.driverProfiles = driverProfiles;
    }

    /**
     * Checks that a customer can drive a category on the pick-up date, with the age band of the quote.
     *
     * @param customerId customer who books
     * @param category   category of the quote
     * @param pickupDate pick-up date, at the stations
     * @param quoteId    quote booked
     * @param quotedBand age band the quote was priced for
     */
    public void check(UUID customerId, CategoryView category, LocalDate pickupDate, UUID quoteId,
            DriverAgeBand quotedBand) {
        EligibilityPolicy.check(category, driverProfiles.on(customerId, pickupDate), quoteId, quotedBand);
    }
}
