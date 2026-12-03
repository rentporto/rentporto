package pt.rentporto.booking.pricing.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pt.rentporto.booking.pricing.application.service.FleetCategories;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.booking.testing.CategoryCodes;
import pt.rentporto.web.testing.TestJwt;

/**
 * A pricing manager changes the rates, seasons, fees, extras and coverages through the API, without reinstalling the
 * system, and the next quote uses the new rate.
 */
@BookingServiceTest
class PriceListTest {

    private static final String PRICING_MANAGER = TestJwt.bearer("precos", "PRICING_MANAGER");

    private static final String INITIAL_FEES = """
            [{"code":"AIRPORT","amount":{"amountCents":2500,"currency":"EUR"},"per":"RENTAL"},
             {"code":"ONE_WAY","amount":{"amountCents":4000,"currency":"EUR"},"per":"RENTAL"},
             {"code":"YOUNG_DRIVER","amount":{"amountCents":1000,"currency":"EUR"},"per":"DAY"}]
            """;

    private static final String INITIAL_EXTRAS = """
            [{"code":"CHILD_SEAT","name":"Child seat","pricePerDay":{"amountCents":500,"currency":"EUR"},
              "cap":{"amountCents":2500,"currency":"EUR"}},
             {"code":"GPS","name":"GPS navigator","pricePerDay":{"amountCents":700,"currency":"EUR"},
              "cap":{"amountCents":3500,"currency":"EUR"}},
             {"code":"ADDITIONAL_DRIVER","name":"Additional driver","pricePerDay":{"amountCents":800,"currency":"EUR"},
              "cap":{"amountCents":4000,"currency":"EUR"}}]
            """;

    private static final String INITIAL_COVERAGES = """
            [{"code":"BASIC","pricePerDay":{"amountCents":0,"currency":"EUR"},
              "excess":{"amountCents":150000,"currency":"EUR"},"deposit":{"amountCents":120000,"currency":"EUR"}},
             {"code":"MEDIUM","pricePerDay":{"amountCents":1200,"currency":"EUR"},
              "excess":{"amountCents":100000,"currency":"EUR"},"deposit":{"amountCents":60000,"currency":"EUR"}},
             {"code":"FULL","pricePerDay":{"amountCents":2500,"currency":"EUR"},
              "excess":{"amountCents":0,"currency":"EUR"},"deposit":{"amountCents":20000,"currency":"EUR"}}]
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FleetCategories fleet;

    @Test
    void theNextQuoteUsesTheNewRate() throws Exception {
        String code = published();
        saveRate(code, code, 4500).andExpect(status().isOk());
        quote(code).andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].amount.amountCents").value(13500));

        saveRate(code, code, 5000)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryCode").value(code))
                .andExpect(jsonPath("$.dailyRate.amountCents").value(5000));

        mockMvc.perform(get("/rate-cards/" + code).header(HttpHeaders.AUTHORIZATION, PRICING_MANAGER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyRate.amountCents").value(5000));
        quote(code).andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].type").value("BASE_RATE"))
                .andExpect(jsonPath("$.lines[0].amount.amountCents").value(15000))
                .andExpect(jsonPath("$.vat.amountCents").value(4853))
                .andExpect(jsonPath("$.total.amountCents").value(25953));
    }

    @Test
    void aRateForACategoryTheFleetHasNotPublishedIsRejected() throws Exception {
        String code = CategoryCodes.unique();

        saveRate(code, code, 4500)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("UNKNOWN_CATEGORY"));
        mockMvc.perform(get("/rate-cards/" + code).header(HttpHeaders.AUTHORIZATION, PRICING_MANAGER))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RATE_CARD_NOT_FOUND"));
    }

    @Test
    void aUserWithoutThePricingManagerRoleCannotChangeTheRateCard() throws Exception {
        String code = published();

        for (String role : new String[] {"CUSTOMER", "AGENT", "FLEET_MANAGER", "ADMIN"}) {
            mockMvc.perform(put("/rate-cards/" + code)
                            .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("outro", role))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(rateCard(code, 4500)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        mockMvc.perform(get("/rate-cards/" + code).header(HttpHeaders.AUTHORIZATION, PRICING_MANAGER))
                .andExpect(status().isNotFound());
    }

    @Test
    void aRateCardOfAnotherCategoryThanThePathOrOfZeroIsRejected() throws Exception {
        String code = published();

        saveRate(code, published(), 4500)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CATEGORY_CODE_MISMATCH"));
        saveRate(code, code, 0)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_RATE"));
    }

    @Test
    void theSeasonsAreReplacedAsAWholeAndCannotOverlap() throws Exception {
        replace("/seasons", """
                [{"name":"High","from":"2027-07-01","to":"2027-08-31","multiplier":1.4},
                 {"name":"Low","from":"2027-01-07","to":"2027-03-31","multiplier":0.8}]
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Low"))
                .andExpect(jsonPath("$[1].name").value("High"))
                .andExpect(jsonPath("$[1].multiplier").value(1.4));

        replace("/seasons", """
                [{"name":"High","from":"2027-07-01","to":"2027-08-31","multiplier":1.4},
                 {"name":"Late summer","from":"2027-08-31","to":"2027-09-15","multiplier":1.2}]
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("OVERLAPPING_SEASONS"));
        replace("/seasons", """
                [{"name":"Backwards","from":"2027-08-31","to":"2027-07-01","multiplier":1.4}]
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_SEASON"));

        mockMvc.perform(get("/seasons").header(HttpHeaders.AUTHORIZATION, PRICING_MANAGER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        replace("/seasons", "[]").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void theFeesAreReadAndReplacedByThePricingManager() throws Exception {
        mockMvc.perform(get("/fees").header(HttpHeaders.AUTHORIZATION, PRICING_MANAGER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'AIRPORT')].amount.amountCents").value(2500))
                .andExpect(jsonPath("$[?(@.code == 'YOUNG_DRIVER')].per").value("DAY"));

        replace("/fees", """
                [{"code":"AIRPORT","amount":{"amountCents":3000,"currency":"EUR"},"per":"RENTAL"}]
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].amount.amountCents").value(3000));
        replace("/fees", """
                [{"code":"AIRPORT","amount":{"amountCents":3000,"currency":"EUR"},"per":"RENTAL"},
                 {"code":"AIRPORT","amount":{"amountCents":2000,"currency":"EUR"},"per":"DAY"}]
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DUPLICATE_CODE"));

        replace("/fees", INITIAL_FEES).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void anyoneReadsTheExtrasAndOnlyThePricingManagerReplacesThem() throws Exception {
        mockMvc.perform(get("/extras"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'CHILD_SEAT')].cap.amountCents").value(2500));

        replace("/extras", """
                [{"code":"SNOW_CHAINS","name":"Snow chains","pricePerDay":{"amountCents":600,"currency":"EUR"},
                  "cap":{"amountCents":3000,"currency":"EUR"}}]
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("SNOW_CHAINS"));
        mockMvc.perform(get("/extras")).andExpect(jsonPath("$.length()").value(1));
        replace("/extras", """
                [{"code":"GPS","name":"GPS navigator","pricePerDay":{"amountCents":700,"currency":"EUR"},
                  "cap":{"amountCents":500,"currency":"EUR"}}]
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_EXTRA"));
        mockMvc.perform(put("/extras")
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("ana", "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(INITIAL_EXTRAS))
                .andExpect(status().isForbidden());

        replace("/extras", INITIAL_EXTRAS).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void anyoneReadsTheCoveragesAndTheNextQuoteUsesTheNewDeposit() throws Exception {
        mockMvc.perform(get("/coverages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[?(@.code == 'MEDIUM')].deposit.amountCents").value(60000));
        String code = published();
        saveRate(code, code, 4500).andExpect(status().isOk());

        replace("/coverages", INITIAL_COVERAGES.replace("60000", "70000")).andExpect(status().isOk());
        quote(code).andExpect(status().isCreated())
                .andExpect(jsonPath("$.contractTerms.deposit.amountCents").value(70000));

        replace("/coverages", INITIAL_COVERAGES).andExpect(status().isOk());
    }

    @Test
    void aListWithAnInvalidEntryIsAValidationError() throws Exception {
        replace("/fees", """
                [{"code":"AIRPORT","amount":{"amountCents":3000,"currency":"EUR"}}]
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private String published() {
        String code = CategoryCodes.unique();
        fleet.categoryChanged(code, "Group Q - Test", Instant.now());
        return code;
    }

    private ResultActions saveRate(String path, String body, long cents) throws Exception {
        return mockMvc.perform(put("/rate-cards/" + path)
                .header(HttpHeaders.AUTHORIZATION, PRICING_MANAGER)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rateCard(body, cents)));
    }

    private ResultActions replace(String path, String body) throws Exception {
        return mockMvc.perform(put(path)
                .header(HttpHeaders.AUTHORIZATION, PRICING_MANAGER)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions quote(String code) throws Exception {
        LocalDate pickup = LocalDate.now().plusDays(30);
        return mockMvc.perform(post("/quotes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"categoryCode":"%s","pickupStation":"OPO","returnStation":"OPO",
                         "rentalPeriod":{"pickupAt":"%sT09:00:00Z","returnAt":"%sT09:00:00Z"},
                         "driverBirthDate":"1990-05-20","extras":[],"coverage":"MEDIUM"}
                        """.formatted(code, pickup, pickup.plusDays(3))));
    }

    private static String rateCard(String code, long cents) {
        return """
                {"categoryCode":"%s","dailyRate":{"amountCents":%d,"currency":"EUR"}}
                """.formatted(code, cents);
    }
}
