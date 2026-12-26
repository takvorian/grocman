package de.tiktak.grocman.stock.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The value of stock does not drift through rounding (FM-BK-7, D44). */
class EntryPriceTest {

    private static BigDecimal decimal(String value) {
        return new BigDecimal(value);
    }

    @ParameterizedTest // FM-BK-7: the price paid comes back, also at the edges of DECIMAL(15,4) and DECIMAL(12,4)
    @CsvSource({"1.99, 500", "1.99, 3", "10, 7", "0.0001, 99999999999.9999", "99999999.9999, 99999999999.9999",
        "99999999.9999, 0.0001", "99999999.9999, 70000000000.0001", "0, 5"})
    void price_isTheValueOfTheWholeAmount(String price, String amount) {
        BigDecimal perUnit = EntryPrice.perUnit(decimal(price), decimal(amount));

        assertThat(EntryPrice.value(perUnit, decimal(amount))).isEqualByComparingTo(price);
        assertThat(perUnit.precision() - perUnit.scale()).isLessThanOrEqualTo(
                EntryPrice.PRECISION - EntryPrice.SCALE);
    }

    @Test // FM-BK-7: a part is rounded once, half up, never from a rounded price per unit
    void part_isRoundedOnce() {
        BigDecimal perUnit = EntryPrice.perUnit(decimal("1.99"), decimal("3"));

        assertThat(EntryPrice.value(perUnit, BigDecimal.ONE)).isEqualByComparingTo("0.6633");
        assertThat(EntryPrice.shown(EntryPrice.perUnit(decimal("1.99"), decimal("500")))).isEqualByComparingTo(
                "0.0040"); // times 500 this would be 2.00
        assertThat(EntryPrice.value(perUnit, decimal("-3"))).isEqualByComparingTo("-1.99");
    }

    @Test
    void withoutPrice_thereIsNoValue() {
        assertThat(EntryPrice.perUnit(null, BigDecimal.ONE)).isNull();
        assertThat(EntryPrice.value(null, BigDecimal.ONE)).isNull();
        assertThat(EntryPrice.shown(null)).isNull();
    }
}
