package pt.rentporto.gateway;

import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.web.testing.TestJwt;

/**
 * Only a valid token reaches a protected route; the public routes of the catalogue pass without one.
 */
@GatewayTest
class AuthenticationTest {

    @Autowired
    private MockMvc mockMvc;

    @InjectWireMock("auth-service")
    private WireMockServer auth;

    @InjectWireMock("customer-service")
    private WireMockServer customer;

    @InjectWireMock("fleet-service")
    private WireMockServer fleet;

    @InjectWireMock("booking-service")
    private WireMockServer booking;

    @BeforeEach
    void setUp() {
        Jwks.publish(auth);
        customer.stubFor(WireMock.get("/customers/me").willReturn(ok()));
    }

    @Test
    void aProtectedRouteWithoutATokenIsA401() throws Exception {
        mockMvc.perform(get("/api/v1/customers/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        customer.verify(0, anyRequestedFor(anyUrl()));
    }

    @ParameterizedTest
    @MethodSource("pt.rentporto.web.testing.TestJwt#invalidTokens")
    void anInvalidTokenIsA401AndNeverReachesTheService(String token) throws Exception {
        mockMvc.perform(get("/api/v1/customers/me").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        customer.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void aValidTokenReachesTheService() throws Exception {
        mockMvc.perform(get("/api/v1/customers/me")
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer("ana", "CUSTOMER")))
                .andExpect(status().isOk());
    }

    @Test
    void aQuoteIsReadWithoutATokenButTheOtherQuoteRoutesStayProtected() throws Exception {
        booking.stubFor(WireMock.get(WireMock.urlPathMatching("/quotes/.+")).willReturn(ok()));

        mockMvc.perform(get("/api/v1/quotes/7d9f2c4e-1b3a-4c5d-8e6f-0a1b2c3d4e5f")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/quotes")).andExpect(status().isUnauthorized());

        booking.verify(1, WireMock.getRequestedFor(urlPathEqualTo("/quotes/7d9f2c4e-1b3a-4c5d-8e6f-0a1b2c3d4e5f")));
    }

    @Test
    void thePublicRoutesPassWithoutATokenOrWithAnOldOne() throws Exception {
        fleet.stubFor(WireMock.get("/stations").willReturn(ok()));
        auth.stubFor(WireMock.post("/auth/login").willReturn(ok()));

        mockMvc.perform(get("/api/v1/stations")).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/login").header(HttpHeaders.AUTHORIZATION, TestJwt.expired()))
                .andExpect(status().isOk());

        auth.verify(WireMock.postRequestedFor(urlPathEqualTo("/auth/login")));
    }
}
