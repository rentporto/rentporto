/**
 * Internal events of the payments of reservations (ADR-06, ADR-29, ADR-36): the requests to charge and to refund a
 * reservation, which the reservation module publishes and the payment module handles, and the outcome of the charge,
 * which the payment module publishes and the reservation module handles. They belong to the payment module, so the
 * reservation module depends on it and the payment module on no other module.
 */
@NamedInterface("events")
package pt.rentporto.booking.payment.application.model.event;

import org.springframework.modulith.NamedInterface;
