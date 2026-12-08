package pt.rentporto.booking.payment.infrastructure.simulated;

import java.util.Arrays;

/**
 * Test cards of the simulated provider, each with the answer it gives to every operation (ADR-29).
 */
enum TestCard {

    /** Approves everything. */
    OK("card_ok"),
    /** Declines everything. */
    DECLINED("card_declined"),
    /** Approves the charge and the deposit; declines the charge above the deposit. */
    NO_EXTRA("card_no_extra"),
    /** Does not answer within the timeout. */
    SLOW("card_slow"),
    /** Any other card; declines everything. */
    UNKNOWN(null);

    private final String id;

    TestCard(String id) {
        this.id = id;
    }

    /**
     * The test card a payment method stands for.
     *
     * @param paymentMethodId payment method of the reservation, possibly {@code null}
     * @return the card, {@link #UNKNOWN} if it is not a test card
     */
    static TestCard of(String paymentMethodId) {
        return Arrays.stream(values())
                .filter(card -> card.id != null && card.id.equals(paymentMethodId))
                .findFirst()
                .orElse(UNKNOWN);
    }
}
