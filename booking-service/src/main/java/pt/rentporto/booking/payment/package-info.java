/**
 * Payments bounded context. Prepayments, deposits, refunds and receipts, charged through a simulated provider (ADR-29).
 *
 * <p>Other modules use it only through its named interfaces; its tables live in the {@code payment} schema (ADR-15).
 */
@ApplicationModule(displayName = "Payments")
package pt.rentporto.booking.payment;

import org.springframework.modulith.ApplicationModule;
