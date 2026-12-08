package pt.rentporto.booking.payment.infrastructure.simulated;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import pt.rentporto.booking.payment.application.port.PaymentProvider;
import pt.rentporto.booking.testing.BookingServiceTest;

/**
 * The payment module gets the simulated provider through its port, the only adapter in the service.
 */
@BookingServiceTest
class PaymentProviderWiringTest {

    @Autowired
    private PaymentProvider provider;

    @Test
    void thePortOfThePaymentModuleIsServedByTheSimulatedProvider() {
        assertThat(provider).isInstanceOf(SimulatedPaymentProvider.class);
        assertThat(provider.charge("card_ok", UUID.randomUUID(), 30000).approved()).isTrue();
    }
}
