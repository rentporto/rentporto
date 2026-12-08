# ADR-41: The PaymentProvider port and the simulated provider

- **Status:** Accepted
- **Date:** 2026-12-08
- **Deciders:** Nuno Soares, Vitor Sousa
- **References:** ADR-15, ADR-29, ADR-30; backlog RP-36, RP-37 to RP-43, RP-53

## Context

ADR-29 replaced the external provider with a simulated one, in the `payment` module of the booking-service, behind the `PaymentProvider` port, and set the answer of each test card. The stories that charge the prepayment, hold and settle the deposit and refund (RP-37 to RP-43) need that port: which operations it has, what it answers, how a slow provider shows, and how the rest of the code is kept from depending on the simulation.

## Decision

- **Operations:** `PaymentProvider`, in `payment/application/port`, has five: `charge` (the prepayment), `holdDeposit`, `capture` (part of the deposit held, possibly nothing, the rest released), `chargeAboveDeposit` (what is due above the deposit, to the same card) and `refund` (full or partial). Each takes the card, what it refers to and the amount in cents.
- **Answer:** an `Outcome`, approved with the reference of the operation at the provider (`sim_ch_…`, `sim_dp_…`, `sim_cp_…`, `sim_ex_…`, `sim_rf_…`), or declined with a `DeclineReason` (`CARD_DECLINED`, `UNKNOWN_CARD`). A declined operation is an answer, not an error.
- **The card decides:** the card is the `paymentMethodId` of the reservation and is given in every operation; the answers are those of the table in ADR-29. `card_no_extra` approves everything but the charge above the deposit.
- **A slow provider:** `card_slow` keeps the caller waiting for `rentporto.payment.simulated-provider.slow-response` (10 s, in the Config Server), longer than the timeout of the calls to the provider, then throws `PaymentProviderUnavailableException` (`PROVIDER_UNAVAILABLE`, 503). The timeout, the bulkhead and the circuit breaker around the calls belong to their callers (RP-37, RP-53).
- **No state in the provider:** `SimulatedPaymentProvider` keeps nothing between calls. What was charged, held, captured and refunded is kept by the payment module in its schema, so a restart or a second replica of the service gives the same answers.
- **Only the port:** the adapter lives in `payment/infrastructure/simulated` and is package-private. `ArchitectureTest` checks that no class outside the adapter depends on it, that it is the only implementation of the port, and that only the application of the payment module calls the port.
- **Nothing left of the external provider:** its webhook, its client library, its command-line tool and its API key never entered the code. The ADRs that still named it now name the payment provider; only ADR-12 and ADR-29 keep its name, as the decision taken and the one that replaced it.

## Alternatives considered

- **One operation per business step, such as `settleDeposit`** — would put the settlement rules (capture, release, charge above the deposit, outstanding amount) in the adapter, which a real provider would not know.
- **Throw an exception for a declined card** — a declined payment is an expected result of the saga, not a failure.
- **Keep the holds and charges in memory in the simulator, to check the amounts** — lost on a restart and not shared by two replicas; the payment module already keeps them.
- **Sleep forever for `card_slow`** — a caller without a timeout would hang; failing after a delay longer than the timeout keeps the demonstration and bounds the wait.

## Consequences

### Positive

- The stories of the payment module build on one port with every operation of ADR-29, and its answers repeat the same way every time.
- A real provider would replace one package-private class, and the architecture test fails if anything else depends on it.

### Negative

- Every operation must be given the card again, since the provider does not remember it.
- Until the callers wrap the port with a timeout, `card_slow` keeps a thread busy for the whole delay.
