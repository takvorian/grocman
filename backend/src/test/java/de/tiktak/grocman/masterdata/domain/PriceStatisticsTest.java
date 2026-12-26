package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** FM-PR-6: the key figures of a price history. */
class PriceStatisticsTest {

    private static List<Quotient> prices(String... values) {
        return Stream.of(values).map(value -> new Quotient(new BigDecimal(value), BigDecimal.ONE)).toList();
    }

    private static PriceStatistics of(String... values) {
        return PriceStatistics.of(prices(values)).orElseThrow();
    }

    @Test // FM-PR-6: last, lowest, highest, mean and the change against the first price of the period
    void figures_ofSeveralPrices() {
        assertThat(of("2.0000", "1.0000", "4.0000", "2.5000")).isEqualTo(new PriceStatistics(4,
                new BigDecimal("2.5000"), new BigDecimal("1.0000"), new BigDecimal("4.0000"),
                new BigDecimal("2.3750"), new BigDecimal("0.5000"), new BigDecimal("25.00")));
    }

    @Test // FM-PR-6: a price that went down
    void change_canBeNegative() {
        PriceStatistics figures = of("3.0000", "2.0000");

        assertThat(figures.change()).isEqualTo("-1.0000");
        assertThat(figures.changePercent()).isEqualTo("-33.33");
    }

    @Test // FM-PR-6
    void onePrice_isEveryFigureAndHasNotChanged() {
        BigDecimal only = new BigDecimal("1.2900");

        assertThat(of("1.2900")).isEqualTo(new PriceStatistics(1, only, only, only, only, new BigDecimal("0.0000"),
                new BigDecimal("0.00")));
    }

    @Test // FM-PR-6
    void noPrice_hasNoFigures() {
        assertThat(PriceStatistics.of(List.of())).isEmpty();
    }

    @Test // FM-PR-6: rounded half up, once
    void mean_isRoundedHalfUp() {
        assertThat(of("0.0001", "0.0002").mean()).isEqualTo("0.0002");
        assertThat(of("0.0001", "0.0001", "0.0002").mean()).isEqualTo("0.0001");
    }

    private static Quotient price(String packPrice, String content) {
        return new Quotient(new BigDecimal(packPrice), new BigDecimal(content));
    }

    @Test // FM-PR-6: from the prices before they are rounded: 0.0025 and 0.0026 differ by less than they show
    void figures_areNotCalculatedFromRoundedPrices() {
        PriceStatistics figures = PriceStatistics.of(List.of(price("2.54", "1000"), price("2.55", "1000")))
                .orElseThrow();

        assertThat(figures.lowest()).isEqualTo("0.0025");
        assertThat(figures.last()).isEqualTo("0.0026");
        assertThat(figures.change()).isEqualTo("0.0000");
        assertThat(figures.changePercent()).isEqualTo("0.39");
    }

    @Test // FM-PR-6: exact also for packages of different contents: (1/3 + 2/3 + 1/7) / 3
    void mean_ofDifferentContents() {
        assertThat(PriceStatistics.of(List.of(price("1", "3"), price("1", "7"), price("2", "3"))).orElseThrow()
                .mean()).isEqualTo("0.3810");
        assertThat(PriceStatistics.of(List.of(price("0.0001", "3"), price("0.0004", "6"))).orElseThrow().mean())
                .isEqualTo("0.0001");
    }

    @Test // FM-PR-6: there is no percentage of a price of 0
    void percentage_isMissingAfterAFreeStart() {
        PriceStatistics figures = of("0.0000", "1.0000");

        assertThat(figures.change()).isEqualTo("1.0000");
        assertThat(figures.changePercent()).isNull();
    }
}
