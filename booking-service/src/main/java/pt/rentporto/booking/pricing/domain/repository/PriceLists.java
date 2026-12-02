package pt.rentporto.booking.pricing.domain.repository;

import java.util.List;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.Extra;
import pt.rentporto.booking.pricing.domain.model.Fee;
import pt.rentporto.booking.pricing.domain.model.Season;

/**
 * Lists of the price list that are replaced as a whole: seasons, fees, extras and coverages.
 */
public interface PriceLists {

    /**
     * The seasons, by first day.
     *
     * @return the seasons
     */
    List<Season> seasons();

    void replaceSeasons(List<Season> seasons);

    List<Fee> fees();

    void replaceFees(List<Fee> fees);

    List<Extra> extras();

    void replaceExtras(List<Extra> extras);

    List<Coverage> coverages();

    void replaceCoverages(List<Coverage> coverages);
}
