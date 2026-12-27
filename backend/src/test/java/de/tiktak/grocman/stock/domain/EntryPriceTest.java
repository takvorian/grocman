package de.tiktak.grocman.stock.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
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

    private static EntryPrice.Share share(String pricePerUnit, String amount) {
        return new EntryPrice.Share(pricePerUnit == null ? null : decimal(pricePerUnit), decimal(amount));
    }

    @Test // FM-BK-14, D50: weighted with the amounts, exact until the one rounding to 16 places
    void mean_isWeightedAndRoundedOnce() {
        BigDecimal ofThree = EntryPrice.perUnit(decimal("1.99"), decimal("3"));
        BigDecimal ofSeven = EntryPrice.perUnit(decimal("10"), decimal("7"));

        BigDecimal mean = EntryPrice.mean(List.of(new EntryPrice.Share(ofThree, decimal("3")),
                new EntryPrice.Share(ofSeven, decimal("7"))));

        assertThat(mean).isEqualByComparingTo("1.199"); // 11.99 / 10
        assertThat(EntryPrice.value(mean, BigDecimal.TEN)).isEqualByComparingTo("11.99");
        assertThat(EntryPrice.mean(List.of(share("0.004", "500"), share("0.02", "100")))).isEqualByComparingTo(
                "0.0066666666666667");
    }

    @Test // FM-BK-14: at the edges of DECIMAL(15,4) and of the price; a mean is never above the dearest share
    void mean_ofExtremeAmounts() {
        String most = "99999999999.9999";
        String dearest = "999999999999.0000000000000001";

        assertThat(EntryPrice.mean(List.of(share("0.0000000000000001", most), share(dearest, "0.0001"))))
                .isEqualByComparingTo("0.0009999999999991");
        assertThat(EntryPrice.mean(List.of(share(dearest, most), share(dearest, most)))).isEqualByComparingTo(dearest);
        assertThat(EntryPrice.mean(List.of(share("0.0000000000000001", "0.0001"), share("0", most)))).isZero();
    }

    @Test // FM-BK-14: a share without price leaves none; one that cost nothing has a price
    void mean_inventsNoPrice() {
        assertThat(EntryPrice.mean(List.of(share("1", "5"), share(null, "0.0001")))).isNull();
        assertThat(EntryPrice.mean(List.of(share(null, "5"), share(null, "5")))).isNull();
        assertThat(EntryPrice.mean(List.of(share("1", "5"), share("0", "5")))).isEqualByComparingTo("0.5");
    }

    @Test // FM-BK-15, FM-ST-4, D50: the value stays, whatever comes out
    void ofResult_keepsTheValue() {
        BigDecimal ofThree = EntryPrice.perUnit(decimal("1.99"), decimal("3"));

        assertThat(EntryPrice.ofResult(ofThree, decimal("3"), decimal("7"))).isEqualByComparingTo("0.2842857142857143");
        assertThat(EntryPrice.value(EntryPrice.ofResult(ofThree, decimal("3"), decimal("7")), decimal("7")))
                .isEqualByComparingTo("1.99");
        assertThat(EntryPrice.ofResult(null, BigDecimal.ONE, BigDecimal.TEN)).isNull();
        assertThat(EntryPrice.ofResult(BigDecimal.ZERO, BigDecimal.ONE, BigDecimal.TEN)).isZero();
    }

    @Test // D50: 14 digits before the point
    void isStorable_upToTheColumn() {
        assertThat(EntryPrice.isStorable(null)).isTrue();
        assertThat(EntryPrice.isStorable(BigDecimal.ZERO)).isTrue();
        assertThat(EntryPrice.isStorable(EntryPrice.ofResult(decimal("99999999.9999"), decimal("100"),
                decimal("0.0001")))).isTrue();
        assertThat(EntryPrice.isStorable(EntryPrice.ofResult(BigDecimal.ONE, decimal("9999999999.9999"),
                decimal("0.0001")))).isTrue();
        assertThat(EntryPrice.isStorable(EntryPrice.ofResult(BigDecimal.ONE, decimal("10000000000"),
                decimal("0.0001")))).isFalse();
    }

    @Test // FM-BK-18, FM-BK-14, FM-ST-4: exact value afterwards minus exact value before, rounded once
    void valueChange_isTheDifferenceOfTheValues() {
        assertThat(EntryPrice.valueChange(null, share("0.00398", "500"))).isEqualByComparingTo("1.99");
        assertThat(EntryPrice.valueChange(share("0.00398", "500"), share("0.00398", "499")))
                .isEqualByComparingTo("-0.0040");
        assertThat(EntryPrice.valueChange(share("0.00398", "500"), share("0.01", "600"))).isEqualByComparingTo("4.01");
        assertThat(EntryPrice.valueChange(share("0.00003", "1"), share("0.00006", "1"))).isZero(); // not 0.0001 - 0
        assertThat(EntryPrice.valueChange(share("1", "5"), share(null, "5"))).isNull();
        assertThat(EntryPrice.valueChange(share(null, "5"), share("1", "5"))).isNull();
        assertThat(EntryPrice.valueChange(null, share(null, "5"))).isNull();
    }
}
