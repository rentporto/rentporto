package pt.rentporto.booking.pricing.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.CoverageCode;
import pt.rentporto.booking.pricing.domain.model.Extra;
import pt.rentporto.booking.pricing.domain.model.Fee;
import pt.rentporto.booking.pricing.domain.model.Season;
import pt.rentporto.booking.pricing.domain.repository.PriceList;

/**
 * Seasons, fees, extras and coverages in the {@code pricing} schema. A list is replaced by deleting its rows and
 * inserting the new ones, with its table locked against other writers until the end of the transaction, so that two
 * replacements at the same time end with one of the lists, whole, and readers keep seeing the previous list until the
 * commit.
 */
@Repository
class JpaPriceList implements PriceList {

    private final EntityManager entityManager;

    JpaPriceList(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public List<Season> seasons() {
        return entityManager.createQuery("SELECT s FROM Season s ORDER BY s.firstDay", Season.class).getResultList();
    }

    @Override
    public void replaceSeasons(List<Season> seasons) {
        replace("seasons", Season.class, seasons);
    }

    @Override
    public List<Fee> fees() {
        return entityManager.createQuery("SELECT f FROM Fee f ORDER BY f.code", Fee.class).getResultList();
    }

    @Override
    public void replaceFees(List<Fee> fees) {
        replace("fees", Fee.class, fees);
    }

    @Override
    public List<Extra> extras() {
        return entityManager.createQuery("SELECT e FROM Extra e ORDER BY e.code", Extra.class).getResultList();
    }

    @Override
    public void replaceExtras(List<Extra> extras) {
        replace("extras", Extra.class, extras);
    }

    @Override
    public List<Coverage> coverages() {
        return entityManager.createQuery("SELECT c FROM Coverage c ORDER BY c.code", Coverage.class).getResultList();
    }

    @Override
    public Optional<Coverage> coverage(CoverageCode code) {
        return Optional.ofNullable(entityManager.find(Coverage.class, code));
    }

    @Override
    public void replaceCoverages(List<Coverage> coverages) {
        replace("coverages", Coverage.class, coverages);
    }

    private <T> void replace(String table, Class<T> type, List<T> entries) {
        entityManager.createNativeQuery("LOCK TABLE pricing." + table + " IN SHARE ROW EXCLUSIVE MODE")
                .executeUpdate();
        entityManager.createQuery("DELETE FROM " + type.getSimpleName()).executeUpdate();
        entityManager.flush();
        entityManager.clear();
        entries.forEach(entityManager::persist);
        entityManager.flush();
    }
}
