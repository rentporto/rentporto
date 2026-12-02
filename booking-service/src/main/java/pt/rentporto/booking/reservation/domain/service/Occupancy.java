package pt.rentporto.booking.reservation.domain.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import pt.rentporto.booking.reservation.domain.model.CapacityView;
import pt.rentporto.booking.reservation.domain.model.RentalPeriod;

/**
 * The days a reservation occupies its pick-up station, and the availability on those days (Proposal §9.5).
 */
public final class Occupancy {

    /** How many days ahead the capacity is kept, and a reservation can be made. */
    public static final int BOOKING_HORIZON_DAYS = 90;

    private Occupancy() {
    }

    /**
     * The days a reservation occupies its pick-up station: a round trip each day of its period; a one-way rental from
     * the pick-up day to the end of the booking horizon, because its vehicle does not come back.
     *
     * @param period pick-up and return
     * @param oneWay whether the return is at another station
     * @param today  today, at the stations
     * @return the days, in ascending order
     */
    public static List<LocalDate> daysOccupied(RentalPeriod period, boolean oneWay, LocalDate today) {
        LocalDate first = period.pickupDate();
        LocalDate last = oneWay ? today.plusDays(BOOKING_HORIZON_DAYS) : period.returnDate();
        return first.datesUntil(last.isBefore(first) ? first.plusDays(1) : last.plusDays(1)).toList();
    }

    /**
     * The lowest availability across the days. A day beyond the capacity kept has the capacity the Fleet published
     * last and no reservations.
     *
     * @param days      days asked
     * @param capacity  capacity kept for those days
     * @param published capacity the Fleet published last, or zero if it has published none
     * @return the vehicles that can still be promised on every day
     */
    public static int available(List<LocalDate> days, Map<LocalDate, CapacityView> capacity, int published) {
        return days.stream()
                .mapToInt(day -> capacity.containsKey(day) ? capacity.get(day).availability() : published)
                .min()
                .orElse(0);
    }
}
