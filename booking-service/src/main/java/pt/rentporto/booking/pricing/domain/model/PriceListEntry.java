package pt.rentporto.booking.pricing.domain.model;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import pt.rentporto.booking.pricing.domain.exception.DuplicateCodeException;

/**
 * Entry of a list of the price list that is identified by its code: a fee, an extra or a coverage.
 */
public interface PriceListEntry {

    /**
     * Code that identifies the entry in its list.
     *
     * @return the code
     */
    String key();

    /**
     * Checks that no code appears twice in a list.
     *
     * @param entries the list
     * @throws DuplicateCodeException if a code appears twice
     */
    static void requireUniqueCodes(List<? extends PriceListEntry> entries) {
        Set<String> seen = new HashSet<>();
        for (PriceListEntry entry : entries) {
            if (!seen.add(entry.key())) {
                throw new DuplicateCodeException(entry.key());
            }
        }
    }
}
