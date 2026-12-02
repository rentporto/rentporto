package pt.rentporto.booking.reservation.application.service;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.booking.reservation.application.exception.CustomersUnavailableException;
import pt.rentporto.booking.reservation.application.exception.DriverProfileMissingException;
import pt.rentporto.booking.reservation.domain.exception.DriverNotEligibleException;
import pt.rentporto.booking.reservation.domain.model.CategoryView;
import pt.rentporto.booking.reservation.domain.model.DriverAgeBand;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.web.testing.TestJwt;

/**
 * The driver is checked with the profile the customer-service computes for the pick-up date, asked with the token of
 * the customer (RP-27). Without an answer within 2 s, nothing can be booked.
 */
@BookingServiceTest
class DriverEligibilityTest {

    private static final CategoryView ECONOMY = new CategoryView("ECMR", "Group B - Economy", 21, 2);
    private static final LocalDate PICKUP = LocalDate.parse("2027-02-10");

    @Autowired
    private DriverEligibility eligibility;

    @InjectWireMock("customer-service")
    private WireMockServer customers;

    private final UUID customer = UUID.randomUUID();
    private final String token = TestJwt.bearer(customer.toString(), "CUSTOMER");

    @BeforeEach
    void setUp() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, token);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void theProfileIsAskedWithTheTokenOfTheCustomerOnThePickUpDate() {
        answer(okJson(profile(30, 10, true)));

        assertThatCode(() -> eligibility.check(customer, ECONOMY, PICKUP, UUID.randomUUID(), DriverAgeBand.STANDARD))
                .doesNotThrowAnyException();
        customers.verify(getRequestedFor(urlPathEqualTo(path()))
                .withQueryParam("on", equalTo("2027-02-10"))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo(token)));
    }

    @Test
    void aDriverWhoCannotDriveTheCategoryIsRefused() {
        answer(okJson(profile(20, 2, true)));

        assertThatThrownBy(() -> eligibility.check(customer, ECONOMY, PICKUP, UUID.randomUUID(),
                DriverAgeBand.UNDER_25)).isInstanceOf(DriverNotEligibleException.class);
    }

    @Test
    void aCustomerWithoutAProfileIsAskedToFillItIn() {
        answer(aResponse().withStatus(404));

        assertThatThrownBy(() -> eligibility.check(customer, ECONOMY, PICKUP, UUID.randomUUID(),
                DriverAgeBand.STANDARD)).isInstanceOf(DriverProfileMissingException.class);
    }

    @Test
    void withoutAnAnswerWithin2SecondsTheDriverCannotBeChecked() {
        answer(okJson(profile(30, 10, true)).withFixedDelay(5000));
        Instant start = Instant.now();

        assertThatThrownBy(() -> eligibility.check(customer, ECONOMY, PICKUP, UUID.randomUUID(),
                DriverAgeBand.STANDARD))
                .isInstanceOf(CustomersUnavailableException.class)
                .extracting("code").isEqualTo("CUSTOMERS_UNAVAILABLE");
        assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofMillis(2900));

        answer(aResponse().withStatus(500));
        assertThatThrownBy(() -> eligibility.check(customer, ECONOMY, PICKUP, UUID.randomUUID(),
                DriverAgeBand.STANDARD)).isInstanceOf(CustomersUnavailableException.class);
    }

    private void answer(com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder response) {
        customers.stubFor(get(urlPathEqualTo(path())).willReturn(response));
    }

    private String path() {
        return "/internal/customers/" + customer + "/driver-profile";
    }

    private String profile(int age, int licenseYears, boolean licenseValid) {
        return """
                {"customerId": "%s", "on": "2027-02-10", "age": %d, "licenseYears": %d, "licenseValid": %b}"""
                .formatted(customer, age, licenseYears, licenseValid);
    }
}
