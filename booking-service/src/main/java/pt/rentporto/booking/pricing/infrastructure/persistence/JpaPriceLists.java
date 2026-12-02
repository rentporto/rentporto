package pt.rentporto.booking.pricing.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.List;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.pricing.domain.model.Coverage;
import pt.rentporto.booking.pricing.domain.model.Extra;
import pt.rentporto.booking.pricing.domain.model.Fee;
import pt.rentporto.booking.pricing.domain.model.Season;
import pt.rentporto.booking.pricing.domain.repository.PriceLists;

/**
 * Replaces a list by removing its items and storing the new ones in the same transaction, so a quote never sees half
 * of a list.
 */
@Repository
class JpaPriceLists implements PriceLists {

    private final EntityManager entityManager;

    JpaPriceLists(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public List<Season> seasons() {
        return entityManager.createQuery("SELECT s FROM Season s ORDER BY s.firstDay", Season.class).getResultList();
    }

    @Override
    public void replaceSeasons(List<Season> seasons) {
        replace(seasons(), seasons);
    }

    @Override
    public List<Fee> fees() {
        return entityManager.createQuery("SELECT f FROM Fee f ORDER BY f.code", Fee.class).getResultList();
    }

    @Override
    public void replaceFees(List<Fee> fees) {
        replace(fees(), fees);
    }

    @Override
    public List<Extra> extras() {
        return entityManager.createQuery("SELECT e FROM Extra e ORDER BY e.code", Extra.class).getResultList();
    }

    @Override
    public void replaceExtras(List<Extra> extras) {
        replace(extras(), extras);
    }

    @Override
    public List<Coverage> coverages() {
        return entityManager.createQuery("SELECT c FROM Coverage c ORDER BY c.code", Coverage.class)
                .getResultList();
    }

    @Override
    public void replaceCoverages(List<Coverage> coverages) {
        replace(coverages(), coverages);
    }

    private <T> void replace(List<T> current, List<T> replacement) {
        current.forEach(entityManager::remove);
        entityManager.flush();
        replacement.forEach(entityManager::persist);
        entityManager.flush();
    }
}
