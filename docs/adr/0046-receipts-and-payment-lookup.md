# ADR-46: Receipts and the lookup of payments

- **Status:** Accepted
- **Date:** 2026-12-10
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-14, ADR-40, ADR-42, ADR-43, ADR-44, ADR-45; backlog RP-42

## Context

A customer wants to see what they were charged for a reservation: the prepayment, the refunds, and the charges at the return. The contract already had `GET /receipts/{id}` and `GET /payments?reservationId=`, unimplemented. Nothing issues or publishes a receipt identifier: the email at the close of a rental carries none. The amounts of the contract (`Money`) are never negative.

## Decision

- **One receipt per reservation:** the receipt identifier is the reservation. The receipt is computed when it is read, from the payments of the reservation (ADR-42 to ADR-45); nothing is stored.
- **Lines:** the payments that succeeded, in the order they were completed:
  - the prepayment, the capture of the deposit, the charge above it, and the refunds;
  - not the deposit held, which debits nothing, and not a capture of nothing;
  - each line has its `type` (`PREPAYMENT`, `CAPTURE`, `EXTRA_CHARGE`, `REFUND`), a description and a positive amount.
- **Total:** what was charged less what was refunded. The VAT included is 23/123 of the total, rounded once with `HALF_UP` (ADR-14). `issuedAt` is when the last of its payments was completed.
- **Not found:** a reservation whose prepayment never succeeded has no receipt: 404 `RECEIPT_NOT_FOUND`.
- **Ownership:** the receipt is read by its customer only. The payments are listed to their customer, and to an agent or an admin. The payments of another customer get 403 `RESERVATION_NOT_OWNED`, the same code as the reservation (ADR-40), checked against the customer the payments carry. The payment module knows no reservation, so a reservation never charged lists no payments.
- **Payments:** listed in every type and state, the oldest first. The API type gains `CAPTURE`.

## Alternatives considered

- **Store a receipt with an identifier of its own when the rental closes** — the identifier would have to reach the customer through an event and the email; the payments already hold everything a receipt shows.
- **Refunds as lines with no type, told apart by their description** — the sign of a line could only be read from its text.
- **Ask the reservation module for the owner** — the payment module would depend on it (ADR-36); every payment carries its customer.

## Consequences

### Positive

- A receipt is always up to date with the payments, including a refund or a charge after the return.
- The customer finds the receipt from the reservations they already list.

### Negative

- A receipt has no fixed number; a receipt for tax purposes would need one, issued once.
