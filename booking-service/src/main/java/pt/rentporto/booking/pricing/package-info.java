/**
 * Pricing bounded context. Rate cards, seasons, fees, extras, coverages and quotes.
 *
 * <p>Other modules use it only through its named interfaces; its tables live in the {@code pricing} schema (ADR-15).
 */
@ApplicationModule(displayName = "Pricing")
package pt.rentporto.booking.pricing;

import org.springframework.modulith.ApplicationModule;
