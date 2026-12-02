package pt.rentporto.booking.pricing.domain.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import pt.rentporto.booking.pricing.domain.exception.InvalidPriceListException;
import pt.rentporto.booking.pricing.domain.model.Season;

/**
 * Rules of a list of the price list that its items cannot check on their own.
 */
public final class PriceListRules {

    private PriceListRules() {
    }

    /**
     * Checks that no two seasons overlap, so each day has at most one multiplier.
     *
     * @param seasons the seasons
     * @throws InvalidPriceListException if two seasons share a day
     */
    public static void checkSeasons(List<Season> seasons) {
        for (int i = 0; i < seasons.size(); i++) {
            for (int j = i + 1; j < seasons.size(); j++) {
                if (seasons.get(i).overlaps(seasons.get(j))) {
                    throw new InvalidPriceListException("The seasons " + seasons.get(i).name() + " and "
                            + seasons.get(j).name() + " overlap");
                }
            }
        }
    }

    /**
     * Checks that no two items of a list have the same code.
     *
     * @param items the items
     * @param code  code of an item
     * @param what  what the items are, e.g. {@code extras}
     * @param <T>   type of the items
     * @throws InvalidPriceListException if a code repeats
     */
    public static <T> void checkUniqueCodes(List<T> items, Function<T, ?> code, String what) {
        Set<Object> codes = new HashSet<>();
        for (T item : items) {
            if (!codes.add(code.apply(item))) {
                throw new InvalidPriceListException("Two " + what + " have the code " + code.apply(item));
            }
        }
    }
}
