package pt.rentporto.booking.pricing.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.pricing.application.service.FleetCategories;
import pt.rentporto.booking.pricing.application.service.PriceListManagement;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.CoverageCode;
import pt.rentporto.booking.pricing.domain.model.DriverAgeBand;
import pt.rentporto.booking.pricing.domain.model.FuelCharges;
import pt.rentporto.booking.pricing.domain.model.Money;
import pt.rentporto.booking.pricing.domain.model.Prices;
import pt.rentporto.booking.pricing.domain.model.PublishedCategory;
import pt.rentporto.booking.pricing.domain.model.Quote;
import pt.rentporto.booking.pricing.domain.model.RateCard;
import pt.rentporto.booking.pricing.domain.model.RentalRequest;
import pt.rentporto.booking.pricing.domain.repository.Quotes;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;
import pt.rentporto.web.testing.TestJwt;

/**
 * Anyone gets a quote, without logging in, priced with the rules and the price list as it is when the quote is
 * issued: the rate by season, the duration discount, the extras up to their cap, the coverage and the fees. The quote
 * keeps those values and its contract terms, and can be read again until it expires 15 minutes later.
 */
@BookingServiceTest
class QuotesTest {

    private static final LocalDate PICKUP = LocalDate.now().plusDays(30);
    private static final String PRICING_MANAGER = TestJwt.bearer("precos", "PRICING_MANAGER");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FleetCategories fleet;

    @Autowired
    private PriceListManagement priceList;

    @Autowired
    private Quotes quotes;

    @Autowired
    private TransactionTemplate transaction;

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
                .andExpect(jsonPath("$.contractTerms.dailyRate.amountCents").value(4500))
                .andExpect(jsonPath("$.contractTerms.extras.length()").value(0))
                .andExpect(jsonPath("$.contractTerms.coverage").value("MEDIUM"))
                .andExpect(jsonPath("$.contractTerms.excess.amountCents").value(100000))
                .andExpect(jsonPath("$.contractTerms.deposit.amountCents").value(60000))
                .andExpect(jsonPath("$.contractTerms.fuelPricePerLitre.amountCents").value(215))
                .andExpect(jsonPath("$.contractTerms.refuellingFee.amountCents").value(2500))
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

    @Test
    void eachDayOfAPeriodThatSpansTwoSeasonsUsesTheMultiplierOfItsSeason() throws Exception {
        String code = withRate(4500);
        replaceSeasons("""
                [{"name":"Mid","from":"%s","to":"%s","multiplier":1.2},
                 {"name":"High","from":"%s","to":"%s","multiplier":1.4}]
                """.formatted(PICKUP.minusDays(10), PICKUP.plusDays(1), PICKUP.plusDays(2), PICKUP.plusDays(40)))
                .andExpect(status().isOk());
        try {
            // 2 days in Mid, 2 in High: 4500×1.2×2 + 4500×1.4×2 + 1200×4 = 10800 + 12600 + 4800 = 28200;
            // VAT 6486; total 34686
            quote(code, 4, "MEDIUM", "[]")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.lines[*].type").value(contains("SEASON", "SEASON", "COVERAGE")))
                    .andExpect(jsonPath("$.lines[*].amount.amountCents").value(contains(10800, 12600, 4800)))
                    .andExpect(jsonPath("$.total.amountCents").value(34686));
        } finally {
            replaceSeasons("[]").andExpect(status().isOk());
        }
    }

    @Test
    void aRentalOf7DaysTakes10PercentOffTheRateAndTheExtrasStayWithinTheirCap() throws Exception {
        String code = withRate(4500);

        // 4500×7 = 31500; discount 3150; child seat × 2: min(500×7, 2500) × 2 = 5000; coverage 1200×7 = 8400;
        // 31500 − 3150 + 5000 + 8400 = 41750; VAT 9602.50 → 9603; total 51353
        quote(code, 7, "MEDIUM", """
                [{"code":"CHILD_SEAT","quantity":2}]""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[*].type")
                        .value(contains("BASE_RATE", "DURATION_DISCOUNT", "EXTRA", "COVERAGE")))
                .andExpect(jsonPath("$.lines[*].amount.amountCents").value(contains(31500, 3150, 5000, 8400)))
                .andExpect(jsonPath("$.vat.amountCents").value(9603))
                .andExpect(jsonPath("$.total.amountCents").value(51353));
    }

    @Test
    void theExcessAndTheDepositAreThoseOfTheCoverageChosen() throws Exception {
        String code = withRate(4500);

        quote(code, 3, "BASIC", "[]")
                .andExpect(jsonPath("$.contractTerms.excess.amountCents").value(150000))
                .andExpect(jsonPath("$.contractTerms.deposit.amountCents").value(120000));
        quote(code, 3, "FULL", "[]")
                .andExpect(jsonPath("$.lines[1].amount.amountCents").value(7500))
                .andExpect(jsonPath("$.contractTerms.excess.amountCents").value(0))
                .andExpect(jsonPath("$.contractTerms.deposit.amountCents").value(20000));
    }

    @Test
    void anExtraThatIsNotOfferedOrChosenTwiceIsRejected() throws Exception {
        String code = withRate(4500);

        quote(code, 3, "MEDIUM", """
                [{"code":"SNOW_CHAINS","quantity":1}]""")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("UNKNOWN_EXTRA"));
        quote(code, 3, "MEDIUM", """
                [{"code":"GPS","quantity":1},{"code":"GPS","quantity":2}]""")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DUPLICATE_CODE"));
        quote(code, 3, "MEDIUM", """
                [{"code":"GPS","quantity":0}]""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void theContractTermsCarryTheExtrasChosenWithTheirPriceCapAndUnits() throws Exception {
        String code = withRate(4500);

        quote(code, 3, "FULL", """
                [{"code":"CHILD_SEAT","quantity":2}]""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contractTerms.extras[0].code").value("CHILD_SEAT"))
                .andExpect(jsonPath("$.contractTerms.extras[0].pricePerDay.amountCents").value(500))
                .andExpect(jsonPath("$.contractTerms.extras[0].cap.amountCents").value(2500))
                .andExpect(jsonPath("$.contractTerms.extras[0].quantity").value(2))
                .andExpect(jsonPath("$.contractTerms.coverage").value("FULL"));
    }

    @Test
    void anIssuedQuoteKeepsItsValuesWhenTheRateCardChanges() throws Exception {
        String code = withRate(4500);
        String issued = quote(code, "OPO", "MAT", "1990-05-20", null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String quoteId = JsonPath.read(issued, "$.quoteId");

        priceList.saveRateCard(code, Money.ofCents(9900));

        mockMvc.perform(get("/quotes/" + quoteId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quoteId").value(quoteId))
                .andExpect(jsonPath("$.lines[0].amount.amountCents").value(13500))
                .andExpect(jsonPath("$.total.amountCents").value(29028))
                .andExpect(jsonPath("$.contractTerms.dailyRate.amountCents").value(4500))
                .andExpect(jsonPath("$.expiresAt").value((String) JsonPath.read(issued, "$.expiresAt")));
    }

    @Test
    void aQuoteOlderThanFifteenMinutesIsExpired() throws Exception {
        UUID quoteId = UUID.randomUUID();
        Instant issuedAt = Instant.now().minus(Duration.ofMinutes(16));
        PublishedCategory category = PublishedCategory.publish(CategoryCodes.unique(), "Group Q - Test", issuedAt);
        RentalRequest rental = new RentalRequest(category.code(), "CMP", "CMP", issuedAt.plus(Duration.ofDays(30)),
                issuedAt.plus(Duration.ofDays(33)), LocalDate.now().plusDays(30), DriverAgeBand.STANDARD,
                CoverageCode.MEDIUM, List.of());
        Prices prices = new Prices(RateCard.create(category, Money.ofCents(4500), issuedAt),
                Coverage.of(CoverageCode.MEDIUM, Money.ofCents(1200), Money.ofCents(100000), Money.ofCents(60000)),
                List.of(), List.of(), List.of(), new FuelCharges(Money.ofCents(215), Money.ofCents(2500)));
        transaction.executeWithoutResult(status ->
                quotes.add(Quote.issue(quoteId, null, rental, prices, false, issuedAt)));

        mockMvc.perform(get("/quotes/" + quoteId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTE_EXPIRED"));
    }

    @Test
    void aQuoteThatDoesNotExistIsNotFound() throws Exception {
        mockMvc.perform(get("/quotes/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("QUOTE_NOT_FOUND"));
        mockMvc.perform(get("/quotes/not-a-quote")).andExpect(status().isBadRequest());
    }

    private String withRate(long cents) {
        String code = CategoryCodes.unique();
        fleet.categoryChanged(code, "Group Q - Test", Instant.now());
        priceList.saveRateCard(code, Money.ofCents(cents));
        return code;
    }

    private ResultActions quote(String code, String pickupStation, String returnStation, String birthDate,
            String idempotencyKey) throws Exception {
        return quote(code, pickupStation, returnStation, birthDate, idempotencyKey, 3, "MEDIUM", "[]");
    }

    private ResultActions quote(String code, int days, String coverage, String extras) throws Exception {
        return quote(code, "CMP", "CMP", "1990-05-20", null, days, coverage, extras);
    }

    private ResultActions quote(String code, String pickupStation, String returnStation, String birthDate,
            String idempotencyKey, int days, String coverage, String extras) throws Exception {
        MockHttpServletRequestBuilder request = post("/quotes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"categoryCode":"%s","pickupStation":"%s","returnStation":"%s",
                         "rentalPeriod":{"pickupAt":"%sT09:00:00Z","returnAt":"%sT09:30:00Z"},
                         "driverBirthDate":"%s","extras":%s,"coverage":"%s"}
                        """.formatted(code, pickupStation, returnStation, PICKUP, PICKUP.plusDays(days), birthDate,
                        extras, coverage));
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(request);
    }

    private ResultActions replaceSeasons(String seasons) throws Exception {
        return mockMvc.perform(put("/seasons")
                .header(HttpHeaders.AUTHORIZATION, PRICING_MANAGER)
                .contentType(MediaType.APPLICATION_JSON)
                .content(seasons));
    }
}
