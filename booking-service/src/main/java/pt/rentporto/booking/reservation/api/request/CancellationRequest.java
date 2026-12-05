package pt.rentporto.booking.reservation.api.request;

import jakarta.validation.constraints.Size;

/**
 * Cancellation of a reservation.
 *
 * @param reason why the reservation is cancelled; optional, at most 500 characters
 */
public record CancellationRequest(@Size(max = 500) String reason) {
}
