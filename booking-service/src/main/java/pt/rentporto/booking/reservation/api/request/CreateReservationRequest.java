package pt.rentporto.booking.reservation.api.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Booking of a quote, paid with a test card of the simulated payment provider (ADR-29): {@code card_ok} approves,
 * {@code card_declined} declines, {@code card_no_extra} declines only the charges above the deposit and
 * {@code card_slow} does not answer in time.
 *
 * @param quoteId         quote to book; must not have expired nor been used
 * @param paymentMethodId test card, e.g. {@code card_ok}; at most 100 characters
 */
public record CreateReservationRequest(@NotNull UUID quoteId, @NotBlank @Size(min = 1, max = 100) String paymentMethodId) {
}
