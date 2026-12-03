package pt.rentporto.booking.pricing.application.port;

import pt.rentporto.booking.pricing.domain.model.FuelCharges;

/**
 * Fuel charges frozen in the contract terms of each quote. Implemented in the infrastructure.
 */
public interface FuelPrices {

    /**
     * The fuel charges in force.
     *
     * @return the price per litre and the refuelling fee
     */
    FuelCharges current();
}
