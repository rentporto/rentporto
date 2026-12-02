package pt.rentporto.booking.pricing.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import pt.rentporto.booking.pricing.application.service.FleetCategories;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;

/**
 * Anyone gets a quote, without logging in, priced with the mandatory rules and the price list as it is when the quote
 * is issued.
 */
@BookingServiceTest
class QuotesTest {

    private static final LocalDate PICKUP = LocalDate.now().plusDays(30);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FleetCategories fleet;

    @Autowired
    private PriceListManagement priceList;

    @Test
    void aQuoteHasTheRateTheCoverageTheFeesThatApplyTheVatAndExpiresInFifteenMinutes() throws Exception {
        String code = withRate(4500);

        // 4500×3 + 1200×3 + airport 2500 + one-way 4000 = 23600; VAT 5428; total 29028
        String body = quote(code, "OPO", "MAT", "1990-05-20", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quoteId").isNotEmpty())
                .andExpect(jsonPath("$.categoryCode").value(code))
                .andExpect(jsonPath("$.pickupStation").value("OPO"))
                .andExpect(jsonPath("$.returnStation").value("MAT"))
                .andExpect(jsonPath("$.rentalDays").value(3))
                .andExpect(jsonPath("$.driverAgeBand").value("STANDARD"))
                .andExpect(jsonPath("$.lines[*].type")
                        .value(contains("BASE_RATE", "COVERAGE", "AIRPORT_FEE", "ONE_WAY_FEE")))
                .andExpect(jsonPath("$.lines[*].amount.amountCents").value(contains(13500, 3600, 2500, 4000)))
                .andExpect(jsonPath("$.lines[0].description").value("Daily rate, 3 days at 45.00 EUR per day"))
                .andExpect(jsonPath("$.vat.amountCents").value(5428))
                .andExpect(jsonPath("$.total.amountCents").value(29028))
                .andExpect(jsonPath("$.excess.amountCents").value(100000))
                .andExpect(jsonPath("$.securityDeposit.amountCents").value(60000))
                .andReturn().getResponse().getContentAsString();

        OffsetDateTime expiresAt = OffsetDateTime.parse(JsonPath.read(body, "$.expiresAt"));
        assertThat(expiresAt.toInstant())
                .isBetween(Instant.now().plusSeconds(14 * 60), Instant.now().plusSeconds(15 * 60));
    }

    @Test
    void aRentalThatStartsAndEndsAtTheSameCityStationPaysNoFees() throws Exception {
        String code = withRate(4500);

        // 4500×3 + 1200×3 = 17100; VAT 3933; total 21033
        quote(code, "CMP", "CMP", "1990-05-20", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[*].type").value(contains("BASE_RATE", "COVERAGE")))
                .andExpect(jsonPath("$.total.amountCents").value(21033));
    }

    @Test
    void aDriverUnder25OnTheDayOfThePickUpPaysTheYoungDriverFeePerDay() throws Exception {
        String code = withRate(4500);

        // 4500×3 + 1200×3 + young driver 1000×3 = 20100; VAT 4623; total 24723
        quote(code, "CMP", "CMP", PICKUP.minusYears(25).plusDays(1).toString(), null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.driverAgeBand").value("UNDER_25"))
                .andExpect(jsonPath("$.lines[2].type").value("YOUNG_DRIVER_FEE"))
                .andExpect(jsonPath("$.lines[2].amount.amountCents").value(3000))
                .andExpect(jsonPath("$.total.amountCents").value(24723));
    }

    @Test
    void theSameIdempotencyKeyGetsTheSameQuote() throws Exception {
        String code = withRate(4500);
        String key = "quote-" + code;

        String first = JsonPath.read(quote(code, "OPO", "MAT", "1990-05-20", key).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.quoteId");
        priceList.saveRateCard(code, Money.ofCents(9900));

        quote(code, "OPO", "MAT", "1990-05-20", key)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quoteId").value(first))
                .andExpect(jsonPath("$.lines[0].amount.amountCents").value(13500));
        quote(code, "OPO", "MAT", "1990-05-20", null)
                .andExpect(jsonPath("$.lines[0].amount.amountCents").value(29700));
    }

    @Test
    void aCategoryWithoutARateCannotBeQuoted() throws Exception {
        String code = CategoryCodes.unique();
        fleet.categoryChanged(code, "Group Q - Test", Instant.now());

        quote(code, "OPO", "MAT", "1990-05-20", null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("NO_RATE_FOR_CATEGORY"));
    }

    private String withRate(long cents) {
        String code = CategoryCodes.unique();
        fleet.categoryChanged(code, "Group Q - Test", Instant.now());
        priceList.saveRateCard(code, Money.ofCents(cents));
        return code;
    }

    private ResultActions quote(String code, String pickupStation, String returnStation, String birthDate,
            String idempotencyKey) throws Exception {
        MockHttpServletRequestBuilder request = post("/quotes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"categoryCode":"%s","pickupStation":"%s","returnStation":"%s",
                         "rentalPeriod":{"pickupAt":"%sT09:00:00Z","returnAt":"%sT09:30:00Z"},
                         "driverBirthDate":"%s","extras":[],"coverage":"MEDIUM"}
                        """.formatted(code, pickupStation, returnStation, PICKUP, PICKUP.plusDays(3), birthDate));
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(request);
    }
}
