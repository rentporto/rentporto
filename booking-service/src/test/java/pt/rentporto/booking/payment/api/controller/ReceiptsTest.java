package pt.rentporto.booking.payment.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import pt.rentporto.booking.payment.domain.model.Payment;
import pt.rentporto.booking.payment.domain.repository.Payments;
import pt.rentporto.booking.testing.BookingServiceTest;
import pt.rentporto.web.testing.TestJwt;

/**
 * The receipt of a reservation itemises what succeeded: the prepayment, the refunds and the charges at the return,
 * with the VAT included in the net total; only its customer reads it. The payments of a reservation are listed in
 * every state, to its customer and to the staff.
 */
@BookingServiceTest
class ReceiptsTest {

    private static final Instant T0 = Instant.parse("2027-03-01T10:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private Payments payments;

    @Autowired
    private TransactionTemplate transaction;

    @Test
    void theCustomerSeesThePrepaymentTheChargesAndTheRefundsItemised() throws Exception {
        Rental rental = returned(UUID.randomUUID());

        receipt(rental.reservation(), rental.customer())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptId").value(rental.reservation().toString()))
                .andExpect(jsonPath("$.reservationId").value(rental.reservation().toString()))
                .andExpect(jsonPath("$.lines.length()").value(4))
                .andExpect(jsonPath("$.lines[0].type").value("PREPAYMENT"))
                .andExpect(jsonPath("$.lines[0].description").value("Prepayment of the reservation"))
                .andExpect(jsonPath("$.lines[0].amount.amountCents").value(30000))
                .andExpect(jsonPath("$.lines[1].type").value("CAPTURE"))
                .andExpect(jsonPath("$.lines[1].amount.amountCents").value(20000))
                .andExpect(jsonPath("$.lines[2].type").value("EXTRA_CHARGE"))
                .andExpect(jsonPath("$.lines[2].amount.amountCents").value(5000))
                .andExpect(jsonPath("$.lines[3].type").value("REFUND"))
                .andExpect(jsonPath("$.lines[3].description").value("Refund of the cancelled reservation"))
                .andExpect(jsonPath("$.lines[3].amount.amountCents").value(10000))
                .andExpect(jsonPath("$.total.amountCents").value(45000))
                .andExpect(jsonPath("$.total.currency").value("EUR"))
                .andExpect(jsonPath("$.vat.amountCents").value(8415))
                .andExpect(jsonPath("$.issuedAt").value("2027-03-01T10:05:00Z"));
    }

    @Test
    void aReceiptOfAnotherCustomerIs403() throws Exception {
        Rental rental = returned(UUID.randomUUID());

        receipt(rental.reservation(), UUID.randomUUID())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_OWNED"));
    }

    @Test
    void aReservationNeverChargedHasNoReceipt() throws Exception {
        UUID customer = UUID.randomUUID();
        Payment declined = prepayment(customer);
        transaction.executeWithoutResult(status ->
                payments.lock(declined.id()).orElseThrow().fail("CARD_DECLINED", T0));

        receipt(declined.reservationId(), customer)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RECEIPT_NOT_FOUND"));
        receipt(UUID.randomUUID(), customer)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RECEIPT_NOT_FOUND"));
    }

    @Test
    void theCustomerAndTheStaffListThePaymentsInEveryState() throws Exception {
        Rental rental = returned(UUID.randomUUID());

        for (String bearer : new String[] {
                TestJwt.bearer(rental.customer().toString(), "CUSTOMER"),
                TestJwt.bearer("agent", "AGENT"),
                TestJwt.bearer("admin", "ADMIN")}) {
            mockMvc.perform(get("/payments").param("reservationId", rental.reservation().toString())
                            .header(HttpHeaders.AUTHORIZATION, bearer))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(8))
                    .andExpect(jsonPath("$[?(@.type == 'PREPAYMENT')].status").value("SUCCEEDED"))
                    .andExpect(jsonPath("$[?(@.type == 'PREPAYMENT')].amount.amountCents").value(30000))
                    .andExpect(jsonPath("$[?(@.type == 'REFUND')].amount.amountCents").value(10000))
                    .andExpect(jsonPath("$[?(@.type == 'EXTRA_CHARGE')].amount.amountCents").value(5000))
                    .andExpect(jsonPath("$[*].reservationId").value(
                            Matchers.everyItem(Matchers.is(rental.reservation().toString()))))
                    .andExpect(jsonPath("$[?(@.type == 'DEPOSIT')].amount.amountCents").value(
                            Matchers.contains(100000, 100000, 100000)))
                    .andExpect(jsonPath("$[?(@.type == 'CAPTURE')].amount.amountCents").value(
                            Matchers.containsInAnyOrder(20000, 0)))
                    .andExpect(jsonPath("$[?(@.status == 'FAILED')].type").value("DEPOSIT"));
        }
    }

    @Test
    void thePaymentsOfAnotherCustomerAre403AndOfAReservationNeverChargedNone() throws Exception {
        Rental rental = returned(UUID.randomUUID());

        mockMvc.perform(get("/payments").param("reservationId", rental.reservation().toString())
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(UUID.randomUUID().toString(), "CUSTOMER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("RESERVATION_NOT_OWNED"));
        mockMvc.perform(get("/payments").param("reservationId", UUID.randomUUID().toString())
                        .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(rental.customer().toString(), "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    private ResultActions receipt(UUID id, UUID customer) throws Exception {
        return mockMvc.perform(get("/receipts/{id}", id)
                .header(HttpHeaders.AUTHORIZATION, TestJwt.bearer(customer.toString(), "CUSTOMER")));
    }

    /**
     * A reservation paid, cancelled with a partial refund, as in a test of everything a receipt shows: a deposit held
     * and settled with charges above it, another settled with nothing due, and a third declined.
     */
    private Rental returned(UUID customer) {
        Payment prepayment = prepayment(customer);
        succeed(prepayment, T0);
        Payment refund = Payment.refund(UUID.randomUUID(), reload(prepayment), 10000, "RESERVATION_CANCELLED", T0);
        transaction.executeWithoutResult(status -> payments.addRefundIfAbsent(refund));
        succeed(refund, T0.plusSeconds(300));
        Payment deposit = deposit(prepayment, "a");
        succeed(deposit, T0);
        Payment capture = Payment.capture(UUID.randomUUID(), reload(deposit), 20000, T0);
        Payment extra = Payment.extraCharge(UUID.randomUUID(), reload(deposit), 5000, T0);
        transaction.executeWithoutResult(status -> {
            payments.addSettlementIfAbsent(capture);
            payments.addSettlementIfAbsent(extra);
        });
        succeed(capture, T0.plusSeconds(60));
        succeed(extra, T0.plusSeconds(120));
        Payment discarded = deposit(prepayment, "b");
        succeed(discarded, T0);
        Payment nothing = Payment.capture(UUID.randomUUID(), reload(discarded), 0, T0);
        transaction.executeWithoutResult(status -> payments.addSettlementIfAbsent(nothing));
        succeed(nothing, T0.plusSeconds(180));
        Payment declined = deposit(prepayment, "c");
        transaction.executeWithoutResult(status ->
                payments.lock(declined.id()).orElseThrow().fail("CARD_DECLINED", T0));
        return new Rental(prepayment.reservationId(), customer);
    }

    private Payment deposit(Payment prepayment, String key) {
        Payment deposit = Payment.deposit(UUID.randomUUID(), reload(prepayment), UUID.randomUUID(), 100000, key, T0);
        transaction.executeWithoutResult(status -> payments.addDepositIfAbsent(deposit));
        return deposit;
    }

    private void succeed(Payment payment, Instant at) {
        transaction.executeWithoutResult(status ->
                payments.lock(payment.id()).orElseThrow().succeed("sim_" + UUID.randomUUID(), at));
    }

    private Payment reload(Payment payment) {
        return transaction.execute(status -> payments.withId(payment.id()).orElseThrow());
    }

    private Payment prepayment(UUID customer) {
        Payment prepayment = Payment.prepayment(UUID.randomUUID(), UUID.randomUUID(), customer, 30000, "card_ok", T0);
        transaction.executeWithoutResult(status -> payments.addPrepaymentIfAbsent(prepayment));
        return prepayment;
    }

    private record Rental(UUID reservation, UUID customer) {
    }
}
