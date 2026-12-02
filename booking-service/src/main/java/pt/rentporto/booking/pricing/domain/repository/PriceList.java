package pt.rentporto.booking.pricing.domain.repository;

import java.util.List;
import java.util.Optional;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.CoverageCode;
import pt.rentporto.booking.pricing.domain.model.Extra;
import pt.rentporto.booking.pricing.domain.model.Fee;
import pt.rentporto.booking.pricing.domain.model.Season;

/**
 * Seasons, fees, extras and coverages. Each list is replaced as a whole, one request at a time. Implemented in the
 * infrastructure.
 */
public interface PriceList {

    /**
     * Lists the seasons.
     *
     * @return the seasons, by first day
     */
    List<Season> seasons();

    /**
     * Replaces the seasons.
     *
     * @param seasons the new seasons
     */
    void replaceSeasons(List<Season> seasons);

    /**
     * Lists the fees.
     *
     * @return the fees, by code
     */
    List<Fee> fees();

    /**
     * Replaces the fees.
     *
     * @param fees the new fees
     */
    void replaceFees(List<Fee> fees);

    /**
     * Lists the extras.
     *
     * @return the extras, by code
     */
    List<Extra> extras();

    /**
     * Replaces the extras.
     *
     * @param extras the new extras
     */
    void replaceExtras(List<Extra> extras);

    /**
     * Lists the coverages.
     *
     * @return the coverages, by code
     */
    List<Coverage> coverages();

    /**
     * Finds a coverage.
     *
     * @param code coverage code
     * @return the coverage, if it is offered
     */
    Optional<Coverage> coverage(CoverageCode code);

    /**
     * Replaces the coverages.
     *
     * @param coverages the new coverages
     */
    void replaceCoverages(List<Coverage> coverages);
}
