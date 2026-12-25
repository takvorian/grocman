package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** FM-PR-6: the key figures of a price history. */
class PriceStatisticsTest {

    private static List<BigDecimal> prices(String... values) {
        return Stream.of(values).map(BigDecimal::new).toList();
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

    @Test // FM-PR-6: there is no percentage of a price of 0
    void percentage_isMissingAfterAFreeStart() {
        PriceStatistics figures = of("0.0000", "1.0000");

        assertThat(figures.change()).isEqualTo("1.0000");
        assertThat(figures.changePercent()).isNull();
    }
}
