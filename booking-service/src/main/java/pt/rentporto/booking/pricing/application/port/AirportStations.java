package pt.rentporto.booking.pricing.application.port;

/**
 * Which stations are at an airport, where the airport fee applies. Implemented in the infrastructure.
 */
public interface AirportStations {

    /**
     * Tells whether a station is at an airport.
     *
     * @param stationCode code of the station, e.g. {@code OPO}
     * @return {@code true} if the airport fee applies there
     */
    boolean isAirport(String stationCode);
}
