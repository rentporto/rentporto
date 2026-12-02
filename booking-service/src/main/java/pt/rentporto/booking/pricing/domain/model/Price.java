package pt.rentporto.booking.pricing.domain.model;

import java.util.List;

/**
 * Result of pricing a rental.
 *
 * @param rentalDays    days charged
 * @param driverAgeBand age band of the driver on the pick-up date
 * @param lines         lines, each rounded once
 * @param vat           VAT on the lines, rounded once
 * @param total         lines plus VAT
 * @param terms         terms frozen in the quote
 */
public record Price(
        int rentalDays,
        DriverAgeBand driverAgeBand,
        List<PriceLine> lines,
        Money vat,
        Money total,
        ContractTerms terms) {

    public Price {
        lines = List.copyOf(lines);
    }
}
