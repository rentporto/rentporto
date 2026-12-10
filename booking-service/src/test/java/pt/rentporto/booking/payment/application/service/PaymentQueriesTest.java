package pt.rentporto.booking.payment.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PaymentQueriesTest {

    @Test
    void theVatIncludedInATotalIsTwentyThreeOverOneHundredAndTwentyThreeRoundedHalfUp() {
        assertThat(PaymentQueries.vat(12300)).isEqualTo(2300);
        assertThat(PaymentQueries.vat(45000)).isEqualTo(8415);
        assertThat(PaymentQueries.vat(1)).isZero();
        assertThat(PaymentQueries.vat(3)).isEqualTo(1);
        assertThat(PaymentQueries.vat(0)).isZero();
    }
}
