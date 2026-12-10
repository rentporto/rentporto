package pt.rentporto.booking.payment.application.model;

import java.util.UUID;

/**
 * The rental-service asked to settle a deposit, with {@code SettleDeposit}. Recorded with the message, and handled
 * once it is committed, outside the transaction that consumed it (ADR-45).
 *
 * @param rentalId       rental returned
 * @param depositId      deposit held at pick-up
 * @param amountDueCents what the customer owes at the return, in cents; may exceed the deposit, zero when the
 *                       agreement is discarded
 */
public record DepositSettlementRequested(UUID rentalId, UUID depositId, long amountDueCents) {
}
