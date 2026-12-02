package pt.rentporto.booking.pricing.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi;
import pt.rentporto.booking.pricing.application.port.provided.PricingApi.PricedQuote;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.exception.QuoteExpiredException;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.MutableClock;
import pt.rentporto.web.testing.TestJwt;

/**
 * A customer asks for a quote (RP-25), priced with the rules of RP-23 and RP-24. The price list is the one of the
 * {@code PriceCalculatorTest}, with a daily rate of €40.00 for CDMR and no seasons.
 */
@BookingServiceTest
class QuotesTest {

    private static final String MANAGER = TestJwt.bearer("gestor", "PRICING_MANAGER");
    private static final Instant NOW = Instant.parse("2027-02-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private PriceListManagement priceList;

    @Autowired
    private PricingApi pricing;

    @BeforeEach
    void setUp() throws Exception {
        clock.set(NOW);
        priceList.categoryPublished("CDMR", "Compact");
        manage("/rate-cards/CDMR", """
                {"categoryCode": "CDMR", "dailyRate": {"amountCents": 4000, "currency": "EUR"}}""");
        manage("/seasons", "[]");
        manage("/fees", """
                [{"code": "AIRPORT", "amount": {"amountCents": 2500, "currency": "EUR"}, "per": "RENTAL"},
                 {"code": "ONE_WAY", "amount": {"amountCents": 5000, "currency": "EUR"}, "per": "RENTAL"},
                 {"code": "YOUNG_DRIVER", "amount": {"amountCents": 1000, "currency": "EUR"}, "per": "DAY"}]""");
        manage("/extras", """
                [{"code": "GPS", "name": "GPS", "pricePerDay": {"amountCents": 800, "currency": "EUR"},
                  "cap": {"amountCents": 6000, "currency": "EUR"}}]""");
        manage("/coverages", """
                [{"code": "BASIC", "pricePerDay": {"amountCents": 0, "currency": "EUR"},
                  "excess": {"amountCents": 150000, "currency": "EUR"},
                  "deposit": {"amountCents": 100000, "currency": "EUR"}},
                 {"code": "MEDIUM", "pricePerDay": {"amountCents": 900, "currency": "EUR"},
                  "excess": {"amountCents": 75000, "currency": "EUR"},
                  "deposit": {"amountCents": 50000, "currency": "EUR"}}]""");
    }

    @Test
    void aQuoteHasItsLinesTheAgeBandTheTermsAndAValidityOf15Minutes() throws Exception {
        quote(null, "CDMR", "OPO", "MAT", "1990-01-01", "[]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quoteId").isNotEmpty())
                .andExpect(jsonPath("$.expiresAt").value("2027-02-01T10:15:00Z"))
                .andExpect(jsonPath("$.rentalDays").value(3))
                .andExpect(jsonPath("$.driverAgeBand").value("STANDARD"))
                .andExpect(jsonPath("$.lines[*].type")
                        .value(org.hamcrest.Matchers.contains("BASE_RATE", "COVERAGE", "AIRPORT_FEE", "ONE_WAY_FEE")))
                .andExpect(jsonPath("$.vat.amountCents").value(5106))
                .andExpect(jsonPath("$.total.amountCents").value(27306))
                .andExpect(jsonPath("$.excess.amountCents").value(75000))
                .andExpect(jsonPath("$.securityDeposit.amountCents").value(50000));
    }

    @Test
    void theSameIdempotencyKeyGetsTheSameQuote() throws Exception {
        String key = UUID.randomUUID().toString();

        String first = quoteId(quote(key, "CDMR", "OPO", "MAT", "1990-01-01", "[]"));
        String second = quoteId(quote(key, "CDMR", "OPO", "MAT", "1990-01-01", "[]"));

        assertThat(second).isEqualTo(first);
    }

    @Test
    void aChangeOfTheRateAppliesToNewQuotesButNotToThoseAlreadyIssued() throws Exception {
        UUID issued = UUID.fromString(quoteId(quote(null, "CDMR", "OPO", "MAT", "1990-01-01", "[]")));

        manage("/rate-cards/CDMR", """
                {"categoryCode": "CDMR", "dailyRate": {"amountCents": 5000, "currency": "EUR"}}""");

        PricedQuote original = pricing.validQuote(issued);
        assertThat(original.totalCents()).isEqualTo(27306);
        assertThat(original.terms().dailyRateCents()).isEqualTo(4000);
        // 3 × 50.00 + 27.00 + 25.00 + 50.00 = 252.00, plus 57.96 of VAT
        quote(null, "CDMR", "OPO", "MAT", "1990-01-01", "[]")
                .andExpect(jsonPath("$.lines[0].amount.amountCents").value(15000))
                .andExpect(jsonPath("$.total.amountCents").value(30996));
    }

    @Test
    void aQuoteOlderThan15MinutesHasExpired() throws Exception {
        UUID issued = UUID.fromString(quoteId(quote(null, "CDMR", "OPO", "MAT", "1990-01-01",
                "[{\"code\": \"GPS\", \"quantity\": 1}]")));

        clock.advance(Duration.ofMinutes(14));
        PricedQuote valid = pricing.validQuote(issued);
        assertThat(valid.terms().extras()).containsExactly(new PricingApi.TermsExtra("GPS", 800, 6000));
        assertThat(valid.terms().fuelPricePerLitreCents()).isEqualTo(200);

        clock.advance(Duration.ofMinutes(1));
        assertThatThrownBy(() -> pricing.validQuote(issued))
                .isInstanceOf(QuoteExpiredException.class)
                .extracting("code").isEqualTo("QUOTE_EXPIRED");
    }

    @Test
    void aDriverUnder25IsQuotedWithTheYoungDriverFee() throws Exception {
        quote(null, "CDMR", "CMP", "CMP", "2005-06-01", "[]")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.driverAgeBand").value("UNDER_25"))
                .andExpect(jsonPath("$.lines[2].type").value("YOUNG_DRIVER_FEE"))
                .andExpect(jsonPath("$.lines[2].amount.amountCents").value(3000));
    }

    @Test
    void whatIsNotInThePriceListCannotBeQuoted() throws Exception {
        quote(null, "XDAR", "CMP", "CMP", "1990-01-01", "[]")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("NOT_IN_PRICE_LIST"));
        quote(null, "CDMR", "CMP", "CMP", "1990-01-01", "[{\"code\": \"ROOF_BOX\", \"quantity\": 1}]")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("NOT_IN_PRICE_LIST"));
    }

    @Test
    void aPickUpThatHasPassedCannotBeQuoted() throws Exception {
        clock.set(Instant.parse("2027-03-02T10:00:00Z"));

        quote(null, "CDMR", "CMP", "CMP", "1990-01-01", "[]")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PICKUP_IN_THE_PAST"));
    }

    private ResultActions quote(String idempotencyKey, String category, String pickupStation, String returnStation,
            String birthDate, String extras) throws Exception {
        var request = post("/quotes").contentType(MediaType.APPLICATION_JSON).content("""
                {"categoryCode": "%s", "pickupStation": "%s", "returnStation": "%s",
                 "rentalPeriod": {"pickupAt": "2027-03-01T10:00:00Z", "returnAt": "2027-03-04T10:00:00Z"},
                 "driverBirthDate": "%s", "extras": %s, "coverage": "MEDIUM"}"""
                .formatted(category, pickupStation, returnStation, birthDate, extras));
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(request);
    }

    private static String quoteId(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.quoteId");
    }

    private void manage(String path, String body) throws Exception {
        mockMvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, MANAGER)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }
}
