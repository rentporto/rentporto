package pt.rentporto.booking.testing;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.github.tomakehurst.wiremock.WireMockServer;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.application.service.Quoting;
import pt.rentporto.booking.pricing.domain.model.CoverageCode;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.pricing.domain.model.RentalPeriod;
import pt.rentporto.booking.pricing.domain.model.RentalRequest;
import pt.rentporto.web.testing.TestJwt;

/**
 * Prepares reservations: the categories and capacities the Fleet publishes, quotes issued by Pricing, the driver
 * profiles the customer-service answers, and the request that creates a reservation.
 */
@Component
public class TestBookings {

    private final TestFleet fleet;
    private final PriceListManagement priceList;
    private final Quoting quoting;

    TestBookings(TestFleet fleet, PriceListManagement priceList, Quoting quoting) {
        this.fleet = fleet;
        this.priceList = priceList;
        this.quoting = quoting;
    }

    /**
     * Publishes a category, in the Fleet and in the price list, with a daily rate of €40.00.
     *
     * @param code       ACRISS code
     * @param minimumAge minimum age of the driver
     */
    public void category(String code, int minimumAge) {
        fleet.category(code, "Group " + code, minimumAge, 2);
        priceList.categoryPublished(code, "Group " + code);
        priceList.saveRateCard(code, Money.ofCents(4000));
    }

    public void capacity(String station, String category, int capacity, Instant changedAt) {
        fleet.capacity(station, category, capacity, changedAt);
    }

    /**
     * Issues a quote with the BASIC coverage and no extras.
     *
     * @return the quote identifier
     */
    public UUID quote(String category, String pickupStation, String returnStation, Instant pickupAt,
            Instant returnAt, LocalDate birthDate) {
        return quoting.issue(new RentalRequest(category, pickupStation, returnStation,
                new RentalPeriod(pickupAt, returnAt), birthDate, List.of(), CoverageCode.BASIC),
                UUID.randomUUID().toString()).id();
    }

    /**
     * Makes the customer-service answer a driver profile for a customer, on any date, when the token of the request
     * is sent on.
     */
    public static void driver(WireMockServer customers, UUID customerId, int age, int licenseYears,
            boolean licenseValid) {
        customers.stubFor(get(urlPathEqualTo("/internal/customers/" + customerId + "/driver-profile"))
                .withHeader(HttpHeaders.AUTHORIZATION, matching("Bearer .+"))
                .willReturn(okJson("""
                        {"customerId": "%s", "on": "2027-02-10", "age": %d, "licenseYears": %d,
                         "licenseValid": %b}""".formatted(customerId, age, licenseYears, licenseValid))));
    }

    /**
     * Creates a reservation of a quote, as the customer.
     */
    public static ResultActions reserve(MockMvc mockMvc, UUID customerId, UUID quoteId, String idempotencyKey)
            throws Exception {
        return mockMvc.perform(post("/reservations")
                .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(customerId.toString(), "CUSTOMER"))
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"quoteId": "%s", "paymentMethodId": "card_ok"}""".formatted(quoteId)));
    }
}
