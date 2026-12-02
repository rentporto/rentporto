package pt.rentporto.booking.pricing.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import pt.rentporto.booking.pricing.domain.exception.DuplicateCodeException;
import pt.rentporto.booking.pricing.domain.exception.InvalidExtraException;
import pt.rentporto.booking.pricing.domain.exception.InvalidRateException;
import pt.rentporto.booking.pricing.domain.exception.InvalidSeasonException;
import pt.rentporto.booking.pricing.domain.exception.OverlappingSeasonsException;

class PriceListTest {

    private static final Instant NOW = Instant.parse("2026-06-01T10:00:00Z");

    @Test
    void aSeasonEndsOnOrAfterItsFirstDayAndHasAPositiveMultiplier() {
        assertThatCode(() -> season("One day", "2026-08-15", "2026-08-15")).doesNotThrowAnyException();
        assertThatThrownBy(() -> season("Backwards", "2026-08-15", "2026-08-14"))
                .isInstanceOf(InvalidSeasonException.class);
        assertThatThrownBy(() -> Season.of("Free", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 2), BigDecimal.ZERO))
                .isInstanceOf(InvalidSeasonException.class);
    }

    @Test
    void seasonsThatShareADayAreRejectedAndAdjacentOnesAreNot() {
        Season high = season("High", "2026-07-01", "2026-08-31");

        assertThatCode(() -> Season.requireNoOverlap(List.of(season("Mid", "2026-09-01", "2026-09-30"), high)))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> Season.requireNoOverlap(List.of(season("Easter", "2026-03-28", "2026-04-06"),
                high, season("Late summer", "2026-08-31", "2026-09-15"))))
                .isInstanceOf(OverlappingSeasonsException.class)
                .hasMessageContaining("High")
                .hasMessageContaining("Late summer");
    }

    @Test
    void aCodeCanAppearOnlyOnceInAList() {
        Fee airport = Fee.of(FeeCode.AIRPORT, Money.ofCents(2500), FeeBasis.RENTAL);

        assertThatThrownBy(() -> PriceListEntry.requireUniqueCodes(
                List.of(airport, Fee.of(FeeCode.AIRPORT, Money.ofCents(3000), FeeBasis.DAY))))
                .isInstanceOf(DuplicateCodeException.class)
                .hasMessageContaining("AIRPORT");
    }

    @Test
    void theCapOfAnExtraIsNotBelowThePriceOfOneDay() {
        assertThatThrownBy(() -> Extra.of("GPS", "GPS navigator", Money.ofCents(700), Money.ofCents(500)))
                .isInstanceOf(InvalidExtraException.class);
        assertThat(Extra.of(" GPS ", "GPS navigator", Money.ofCents(700), Money.ofCents(700)).code()).isEqualTo("GPS");
    }

    @Test
    void theDailyRateIsMoreThanZero() {
        PublishedCategory economy = PublishedCategory.publish("ECMR", "Group B - Economy", NOW);

        assertThatThrownBy(() -> RateCard.create(economy, Money.ZERO, NOW)).isInstanceOf(InvalidRateException.class);
        RateCard rateCard = RateCard.create(economy, Money.ofCents(4500), NOW);
        rateCard.change(Money.ofCents(5000), NOW);
        assertThat(rateCard.dailyRate()).isEqualTo(Money.ofCents(5000));
    }

    @Test
    void aChangeOfTheFleetOlderThanTheLastOneIsIgnored() {
        PublishedCategory economy = PublishedCategory.publish("ECMR", "Group B - Economy", NOW);

        assertThat(economy.change("Group B", NOW.minusSeconds(1))).isFalse();
        assertThat(economy.name()).isEqualTo("Group B - Economy");
        assertThat(economy.change("Group B - Economy Plus", NOW.plusSeconds(1))).isTrue();
        assertThat(economy.name()).isEqualTo("Group B - Economy Plus");
    }

    private static Season season(String name, String firstDay, String lastDay) {
        return Season.of(name, LocalDate.parse(firstDay), LocalDate.parse(lastDay), new BigDecimal("1.4"));
    }
}
