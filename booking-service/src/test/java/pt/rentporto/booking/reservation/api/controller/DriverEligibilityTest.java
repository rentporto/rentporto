package pt.rentporto.booking.reservation.api.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.booking.pricing.application.service.FleetCategories;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.reservation.application.service.FleetViews;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;
import pt.rentporto.web.testing.TestJwt;

/**
 * Before anything is booked, the driver is checked against the category of the quote on the day of the pick-up, with
 * the profile the customer-service computes from the token of the customer. The reservation itself comes in RP-28, so
 * a driver who passes the check still gets 501.
 */
@BookingServiceTest
class DriverEligibilityTest {

    private static final LocalDate PICKUP = LocalDate.now().plusDays(30);
    private static final String STANDARD_BIRTH_DATE = "1990-05-20";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FleetCategories pricingCategories;

    @Autowired
    private PriceListManagement priceList;

    @Autowired
    private FleetViews fleet;

    @Autowired
    private Resilience4JCircuitBreakerFactory circuitBreakers;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    @AfterEach
    void closeTheCircuitBreaker() {
        circuitBreakers.getCircuitBreakerRegistry().circuitBreaker("customers").reset();
    }

    @Test
    void aDriverWhoMeetsTheRequirementsPassesTheCheckWithTheTokenOfTheCustomer() throws Exception {
        UUID customer = UUID.randomUUID();
        UUID quote = quote(category(21, 2), STANDARD_BIRTH_DATE);
        profile(customer, 35, 10, true);

        book(customer, quote).andExpect(status().isNotImplemented());

        customers.verify(getRequestedFor(urlPathEqualTo("/internal/customers/" + customer + "/driver-profile"))
                .withQueryParam("on", equalTo(PICKUP.toString()))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo(token(customer))));
    }

    @Test
    void aDriverUnder21OrWithALicenceHeldForLessThanTwoYearsIsNotEligible() throws Exception {
        String category = category(18, 1);
        UUID young = UUID.randomUUID();
        UUID novice = UUID.randomUUID();
        profile(young, 20, 3, true);
        profile(novice, 30, 1, true);

        book(young, quote(category, birthDate(20))).andExpect(notEligible());
        book(novice, quote(category, STANDARD_BIRTH_DATE)).andExpect(notEligible());
    }

    @Test
    void aDriverUnder25IsNotEligibleForAPremiumCategory() throws Exception {
        UUID customer = UUID.randomUUID();
        profile(customer, 24, 5, true);

        book(customer, quote(category(25, 2), birthDate(24))).andExpect(notEligible());
    }

    @Test
    void aQuotePricedForAnotherAgeBandIsRejected() throws Exception {
        UUID customer = UUID.randomUUID();
        profile(customer, 23, 4, true);

        book(customer, quote(category(21, 2), STANDARD_BIRTH_DATE))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("QUOTE_DRIVER_MISMATCH"));
    }

    @Test
    void aCustomerServiceThatDoesNotAnswerWithinTwoSecondsGetsA503() throws Exception {
        UUID customer = UUID.randomUUID();
        UUID quote = quote(category(21, 2), STANDARD_BIRTH_DATE);
        customers.stubFor(get(urlPathMatching("/internal/customers/" + customer + "/driver-profile"))
                .willReturn(okJson(profileJson(customer, 35, 10, true)).withFixedDelay(2500)));

        long started = System.nanoTime();
        book(customer, quote)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("CUSTOMERS_UNAVAILABLE"));

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(2500));
    }

    @Test
    void aCustomerServiceThatFailsGetsA503AndACustomerWithoutAProfileA422() throws Exception {
        UUID failing = UUID.randomUUID();
        UUID withoutProfile = UUID.randomUUID();
        String category = category(21, 2);
        customers.stubFor(get(urlPathMatching("/internal/customers/" + failing + "/driver-profile"))
                .willReturn(aResponse().withStatus(500)));
        customers.stubFor(get(urlPathMatching("/internal/customers/" + withoutProfile + "/driver-profile"))
                .willReturn(aResponse().withStatus(404)));

        book(failing, quote(category, STANDARD_BIRTH_DATE))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("CUSTOMERS_UNAVAILABLE"));
        book(withoutProfile, quote(category, STANDARD_BIRTH_DATE))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DRIVER_PROFILE_MISSING"));
    }

    @Test
    void aQuoteThatDoesNotExistIsNotFoundAndTheCustomerServiceIsNotAsked() throws Exception {
        UUID customer = UUID.randomUUID();

        book(customer, UUID.randomUUID())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("QUOTE_NOT_FOUND"));

        customers.verify(0, getRequestedFor(urlPathMatching("/internal/customers/.*")));
    }

    private String category(int minimumAge, int minimumLicenseYears) {
        String code = CategoryCodes.unique();
        pricingCategories.categoryChanged(code, "Group Q - Test", Instant.now());
        priceList.saveRateCard(code, Money.ofCents(4500));
        fleet.categoryChanged(code, "Group Q - Test", minimumAge, minimumLicenseYears, Instant.now());
        return code;
    }

    private UUID quote(String category, String birthDate) throws Exception {
        String response = mockMvc.perform(post("/quotes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryCode":"%s","pickupStation":"CMP","returnStation":"CMP",
                                 "rentalPeriod":{"pickupAt":"%sT09:00:00Z","returnAt":"%sT09:00:00Z"},
                                 "driverBirthDate":"%s","extras":[],"coverage":"MEDIUM"}
                                """.formatted(category, PICKUP, PICKUP.plusDays(3), birthDate)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(response, "$.quoteId"));
    }

    private void profile(UUID customer, int age, int licenseYears, boolean licenseValid) {
        customers.stubFor(get(urlPathEqualTo("/internal/customers/" + customer + "/driver-profile"))
                .willReturn(okJson(profileJson(customer, age, licenseYears, licenseValid))));
    }

    private static String profileJson(UUID customer, int age, int licenseYears, boolean licenseValid) {
        return """
                {"customerId":"%s","on":"%s","age":%d,"licenseYears":%d,"licenseValid":%b}
                """.formatted(customer, PICKUP, age, licenseYears, licenseValid);
    }

    private ResultActions book(UUID customer, UUID quote) throws Exception {
        return mockMvc.perform(post("/reservations")
                .header(HttpHeaders.AUTHORIZATION, token(customer))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"quoteId":"%s","paymentMethodId":"card_ok"}
                        """.formatted(quote)));
    }

    private static String token(UUID customer) {
        return TestJwt.bearer(customer.toString(), "CUSTOMER");
    }

    private static String birthDate(int age) {
        return PICKUP.minusYears(age).minusDays(1).toString();
    }

    private static org.springframework.test.web.servlet.ResultMatcher notEligible() {
        return result -> {
            status().isUnprocessableContent().match(result);
            jsonPath("$.code").value("DRIVER_NOT_ELIGIBLE").match(result);
        };
    }
}
