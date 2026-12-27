package pt.rentporto.rental.api.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.wiremock.spring.InjectWireMock;
import pt.rentporto.events.topology.CommandQueues;
import pt.rentporto.events.topology.RoutingKeys;
import pt.rentporto.messaging.testing.MessagingRecords;
import pt.rentporto.rental.application.service.PendingAgreements;
import pt.rentporto.rental.domain.model.ConfirmedReservation;
import pt.rentporto.rental.domain.model.DiscardReason;
import pt.rentporto.rental.domain.model.RentalAgreement;
import pt.rentporto.rental.domain.model.RentalStatus;
import pt.rentporto.rental.domain.repository.RentalAgreements;
import pt.rentporto.rental.testing.RentalServiceTest;
import pt.rentporto.rental.testing.Reservations;
import pt.rentporto.web.testing.TestJwt;

/**
 * The agent at the counter registers the pick-up: the rental-service holds the deposit in the payments and gets a
 * vehicle from the fleet, both with the token of the agent and in the trace of the request.
 */
@RentalServiceTest
class PickUpTest {

    private static final String AGENT = TestJwt.bearer("agente", "AGENT");
    private static final String DEPOSITS = "/internal/deposits";
    private static final String ASSIGNMENTS = "/internal/vehicles/assignments";
    private static final String RENTAL_STARTED_QUEUE = "notification.rental-started";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private PendingAgreements pending;

    @Autowired
    private RentalAgreements agreements;

    @Autowired
    private MessagingRecords messaging;

    @Autowired
    private Resilience4JCircuitBreakerFactory circuitBreakers;

    @InjectWireMock("booking-service")
    private WireMockServer payments;

    @InjectWireMock("fleet-service")
    private WireMockServer fleet;

    @BeforeEach
    void setUp() {
        payments.resetAll();
        fleet.resetAll();
    }

    @AfterEach
    void closeTheCircuits() {
        circuitBreakers.getCircuitBreakerRegistry().circuitBreaker("payment").reset();
        circuitBreakers.getCircuitBreakerRegistry().circuitBreaker("fleet").reset();
    }

    @Test
    void thePickUpHoldsTheDepositGetsAVehicleAndStartsTheRentalWithTheTokenOfTheAgent() throws Exception {
        RentalAgreement agreement = awaitingPickup();
        UUID deposit = depositHeld(agreement);
        vehicleAssigned(agreement, "AA-12-BB", 12000);

        pickUp(agreement.id(), """
                {"additionalDrivers": [{"fullName": "Rui Costa", "driverLicense": {"number": "P-7654321 0",
                  "category": "B", "issuingCountry": "PT", "issueDate": "2015-03-01", "expiryDate": "2035-03-01"}}],
                 "notes": "Scratch on the left door"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rentalId").value(agreement.id().toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.licensePlate").value("AA-12-BB"))
                .andExpect(jsonPath("$.pickedUpAt").isNotEmpty())
                .andExpect(jsonPath("$.terms.deposit.amountCents").value(60000));

        payments.verify(postRequestedFor(urlEqualTo(DEPOSITS))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo(AGENT))
                .withHeader("Idempotency-Key", equalTo("deposit-" + agreement.id()))
                .withRequestBody(matchingJsonPath("$.reservationId", equalTo(agreement.reservationId().toString())))
                .withRequestBody(matchingJsonPath("$.amount.amountCents", equalTo("60000"))));
        fleet.verify(postRequestedFor(urlEqualTo(ASSIGNMENTS))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo(AGENT))
                .withHeader("Idempotency-Key", equalTo("assignment-" + agreement.id()))
                .withRequestBody(matchingJsonPath("$.categoryCode", equalTo("ECMR")))
                .withRequestBody(matchingJsonPath("$.station", equalTo("OPO"))));
        RentalAgreement active = agreements.withId(agreement.id()).orElseThrow();
        assertThat(active.depositId()).isEqualTo(deposit);
        assertThat(active.pickupOdometerKm()).isEqualTo(12000);
        assertThat(active.pickupFuelLevelEighths()).isEqualTo(8);
        String started = messaging.outbox(RoutingKeys.RENTAL_STARTED).stream()
                .filter(event -> agreement.id().toString().equals(JsonPath.read(event, "$.payload.rentalId")))
                .findFirst().orElseThrow();
        assertThat(JsonPath.<String>read(started, "$.payload.licensePlate")).isEqualTo("AA-12-BB");
        assertThat(JsonPath.<String>read(started, "$.correlationId")).isEqualTo(agreement.reservationId().toString());
    }

    @Test
    void thePickUpPassesItsTraceToThePaymentsTheFleetAndTheRentalStarted() throws Exception {
        RentalAgreement agreement = awaitingPickup();
        depositHeld(agreement);
        vehicleAssigned(agreement, "CC-34-DD", 8000);
        String traceId = "4bf92f3577b34da6a3ce929d0e0e4736";

        mockMvc.perform(MockMvcRequestBuilders.post("/rentals/{id}/pickup", agreement.id())
                        .header(HttpHeaders.AUTHORIZATION, AGENT)
                        .header("traceparent", "00-" + traceId + "-00f067aa0ba902b7-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());

        String inTheTrace = "00-" + traceId + "-[0-9a-f]{16}-01";
        payments.verify(postRequestedFor(urlEqualTo(DEPOSITS)).withHeader("traceparent", matching(inTheTrace)));
        fleet.verify(postRequestedFor(urlEqualTo(ASSIGNMENTS)).withHeader("traceparent", matching(inTheTrace)));
        assertThat(rentalStarted(agreement).getMessageProperties().<String>getHeader("traceparent"))
                .matches(inTheTrace);
    }

    @Test
    void aRefusedDepositIsA422AndNoVehicleIsAssigned() throws Exception {
        RentalAgreement agreement = awaitingPickup();
        payments.stubFor(post(DEPOSITS).willReturn(problem(422, "DEPOSIT_DECLINED")));

        pickUp(agreement.id(), "{}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DEPOSIT_DECLINED"));

        fleet.verify(0, postRequestedFor(urlEqualTo(ASSIGNMENTS)));
        assertThat(agreements.withId(agreement.id()).orElseThrow().status()).isEqualTo(RentalStatus.AWAITING_PICKUP);
    }

    @Test
    void withoutAVehicleTheDepositStaysHeldAndTheNextTryUsesIt() throws Exception {
        RentalAgreement agreement = awaitingPickup();
        UUID deposit = depositHeld(agreement);
        fleet.stubFor(post(ASSIGNMENTS).willReturn(problem(409, "NO_VEHICLE_AVAILABLE")));

        pickUp(agreement.id(), "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_VEHICLE_AVAILABLE"));
        assertThat(agreements.withId(agreement.id()).orElseThrow().depositId()).isEqualTo(deposit);

        vehicleAssigned(agreement, "CC-34-DD", 500);
        pickUp(agreement.id(), "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.licensePlate").value("CC-34-DD"));
        payments.verify(1, postRequestedFor(urlEqualTo(DEPOSITS)));
    }

    @Test
    void aFleetThatFailsToAnswerIsAskedAgainWithTheSameKey() throws Exception {
        RentalAgreement agreement = awaitingPickup();
        depositHeld(agreement);
        fleet.stubFor(post(ASSIGNMENTS).inScenario("flaky").whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)).willSetStateTo("up"));
        fleet.stubFor(post(ASSIGNMENTS).inScenario("flaky").whenScenarioStateIs("up")
                .willReturn(vehicle("EE-56-FF", 800)));

        pickUp(agreement.id(), "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.licensePlate").value("EE-56-FF"));

        fleet.verify(2, postRequestedFor(urlEqualTo(ASSIGNMENTS))
                .withHeader("Idempotency-Key", equalTo("assignment-" + agreement.id())));
    }

    @Test
    void aFleetThatTakesMoreThan3SecondsIsAskedAgainWithTheSameKey() throws Exception {
        RentalAgreement agreement = awaitingPickup();
        depositHeld(agreement);
        fleet.stubFor(post(ASSIGNMENTS).inScenario("slow").whenScenarioStateIs(Scenario.STARTED)
                .willReturn(vehicle("EE-56-FF", 800).withFixedDelay(4000)).willSetStateTo("fast"));
        fleet.stubFor(post(ASSIGNMENTS).inScenario("slow").whenScenarioStateIs("fast")
                .willReturn(vehicle("EE-56-FF", 800)));

        pickUp(agreement.id(), "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.licensePlate").value("EE-56-FF"));

        fleet.verify(2, postRequestedFor(urlEqualTo(ASSIGNMENTS))
                .withHeader("Idempotency-Key", equalTo("assignment-" + agreement.id())));
    }

    @Test
    void aFleetThatKeepsFailingIsNoLongerCalledUntilTheCircuitCloses() throws Exception {
        fleet.stubFor(post(ASSIGNMENTS).willReturn(aResponse().withStatus(500)));

        for (int i = 0; i < 6; i++) {
            RentalAgreement agreement = awaitingPickup();
            depositHeld(agreement);
            pickUp(agreement.id(), "{}")
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("FLEET_UNAVAILABLE"));
        }

        fleet.verify(5, postRequestedFor(urlEqualTo(ASSIGNMENTS)));
    }

    @Test
    void stationsWithoutAVehicleAreAnswersThatDoNotOpenTheCircuit() throws Exception {
        fleet.stubFor(post(ASSIGNMENTS).willReturn(problem(409, "NO_VEHICLE_AVAILABLE")));
        for (int i = 0; i < 6; i++) {
            RentalAgreement agreement = awaitingPickup();
            depositHeld(agreement);
            pickUp(agreement.id(), "{}").andExpect(status().isConflict());
        }

        RentalAgreement agreement = awaitingPickup();
        depositHeld(agreement);
        vehicleAssigned(agreement, "AA-12-BB", 12000);

        pickUp(agreement.id(), "{}").andExpect(status().isOk());
    }

    @Test
    void paymentsThatDoNotAnswerWithin5SecondsAreA503AndTheAgentCanTryAgain() throws Exception {
        RentalAgreement agreement = awaitingPickup();
        payments.stubFor(post(DEPOSITS).willReturn(deposit(UUID.randomUUID()).withFixedDelay(7000)));
        Instant start = Instant.now();

        pickUp(agreement.id(), "{}")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("PAYMENT_UNAVAILABLE"));

        assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(7));
        fleet.verify(0, postRequestedFor(urlEqualTo(ASSIGNMENTS)));
        payments.resetAll();
        depositHeld(agreement);
        vehicleAssigned(agreement, "AA-12-BB", 12000);
        pickUp(agreement.id(), "{}").andExpect(status().isOk());
        payments.verify(postRequestedFor(urlEqualTo(DEPOSITS))
                .withHeader("Idempotency-Key", equalTo("deposit-" + agreement.id())));
    }

    @Test
    void paymentsThatKeepFailingAreNoLongerCalledUntilTheCircuitCloses() throws Exception {
        payments.stubFor(post(DEPOSITS).willReturn(aResponse().withStatus(500)));

        for (int i = 0; i < 6; i++) {
            pickUp(awaitingPickup().id(), "{}")
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("PAYMENT_UNAVAILABLE"));
        }

        payments.verify(5, postRequestedFor(urlEqualTo(DEPOSITS)));
    }

    @Test
    void refusedCardsAreAnswersThatDoNotOpenTheCircuit() throws Exception {
        payments.stubFor(post(DEPOSITS).willReturn(problem(422, "DEPOSIT_DECLINED")));
        for (int i = 0; i < 6; i++) {
            pickUp(awaitingPickup().id(), "{}").andExpect(status().isUnprocessableContent());
        }

        RentalAgreement agreement = awaitingPickup();
        depositHeld(agreement);
        vehicleAssigned(agreement, "AA-12-BB", 12000);

        pickUp(agreement.id(), "{}").andExpect(status().isOk());
    }

    @Test
    void aPickedUpOrDiscardedAgreementIsA409AndAnUnknownOneA404() throws Exception {
        RentalAgreement agreement = awaitingPickup();
        depositHeld(agreement);
        vehicleAssigned(agreement, "AA-12-BB", 12000);
        pickUp(agreement.id(), "{}").andExpect(status().isOk());

        pickUp(agreement.id(), "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_RENTAL_STATUS"));
        pickUp(UUID.randomUUID(), "{}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RENTAL_NOT_FOUND"));
        payments.verify(1, postRequestedFor(urlEqualTo(DEPOSITS)));
    }

    @Test
    void anAdditionalDriverWithAnExpiredLicenceIsA422BeforeAnyCall() throws Exception {
        RentalAgreement agreement = awaitingPickup();

        pickUp(agreement.id(), """
                {"additionalDrivers": [{"fullName": "Rui Costa", "driverLicense": {"number": "P-7654321 0",
                  "category": "B", "issuingCountry": "PT", "issueDate": "2005-03-01", "expiryDate": "2020-03-01"}}]}
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DRIVER_LICENSE_NOT_VALID"));

        payments.verify(0, postRequestedFor(urlEqualTo(DEPOSITS)));
    }

    @Test
    void aDiscardedAgreementReleasesTheDepositAFailedPickUpLeftHeld() throws Exception {
        RentalAgreement agreement = awaitingPickup();
        UUID deposit = depositHeld(agreement);
        fleet.stubFor(post(ASSIGNMENTS).willReturn(problem(409, "NO_VEHICLE_AVAILABLE")));
        pickUp(agreement.id(), "{}").andExpect(status().isConflict());

        pending.reservationDiscarded(agreement.reservationId(), DiscardReason.NO_SHOW);

        String settle = messaging.outbox(CommandQueues.SETTLE_DEPOSIT).stream()
                .filter(command -> agreement.id().toString().equals(JsonPath.read(command, "$.payload.rentalId")))
                .findFirst().orElseThrow();
        assertThat(JsonPath.<String>read(settle, "$.payload.depositId")).isEqualTo(deposit.toString());
        assertThat(JsonPath.<Integer>read(settle, "$.payload.amountDue.amountCents")).isZero();
    }

    private RentalAgreement awaitingPickup() {
        ConfirmedReservation reservation = Reservations.confirmed();
        pending.reservationConfirmed(reservation);
        return agreements.forReservation(reservation.reservationId()).orElseThrow();
    }

    private Message rentalStarted(RentalAgreement agreement) {
        AtomicReference<Message> started = new AtomicReference<>();
        await().atMost(Duration.ofSeconds(15)).until(() -> {
            Message message = rabbit.receive(RENTAL_STARTED_QUEUE, 500);
            if (message != null && agreement.id().toString().equals(
                    JsonPath.read(new String(message.getBody(), StandardCharsets.UTF_8), "$.payload.rentalId"))) {
                started.set(message);
            }
            return started.get() != null;
        });
        return started.get();
    }

    private UUID depositHeld(RentalAgreement agreement) {
        UUID deposit = UUID.randomUUID();
        payments.stubFor(post(DEPOSITS)
                .withRequestBody(matchingJsonPath("$.rentalId", equalTo(agreement.id().toString())))
                .willReturn(deposit(deposit)));
        return deposit;
    }

    private void vehicleAssigned(RentalAgreement agreement, String plate, long odometerKm) {
        fleet.stubFor(post(ASSIGNMENTS)
                .withRequestBody(matchingJsonPath("$.rentalId", equalTo(agreement.id().toString())))
                .willReturn(vehicle(plate, odometerKm)));
    }

    private static ResponseDefinitionBuilder deposit(UUID deposit) {
        return aResponse().withStatus(201).withHeader("Content-Type", "application/json").withBody("""
                {"depositId": "%s", "amount": {"amountCents": 60000, "currency": "EUR"},
                 "expiresAt": "2026-07-08T09:00:00Z", "status": "AUTHORIZED"}
                """.formatted(deposit));
    }

    private static ResponseDefinitionBuilder vehicle(String plate, long odometerKm) {
        return aResponse().withStatus(201).withHeader("Content-Type", "application/json")
                .withBody("{\"licensePlate\": \"%s\", \"odometerKm\": %d}".formatted(plate, odometerKm));
    }

    private static ResponseDefinitionBuilder problem(int status, String code) {
        return aResponse().withStatus(status).withHeader("Content-Type", "application/problem+json")
                .withBody("{\"status\": %d, \"code\": \"%s\"}".formatted(status, code));
    }

    private ResultActions pickUp(UUID rentalId, String body) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post("/rentals/{id}/pickup", rentalId)
                .header(HttpHeaders.AUTHORIZATION, AGENT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
