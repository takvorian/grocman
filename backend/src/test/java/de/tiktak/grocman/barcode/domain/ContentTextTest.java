package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** FM-BC-2: the content of a package read from its text. */
class ContentTextTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            500 g                | 500    | GRAM
            500g                 | 500    | GRAM
            6 x 0,33 l           | 1.98   | LITRE
            6x330ml              | 1980   | MILLILITRE
            4 × 125 g            | 500    | GRAM
            2 x 3 x 100 g        | 600    | GRAM
            1.000 g              | 1000   | GRAM
            1,000 ml             | 1000   | MILLILITRE
            1 000 g              | 1000   | GRAM
            1.500 kg             | 1.5    | KILOGRAM
            1,5 KG               | 1.5    | KILOGRAM
            0.250 l              | 0.25   | LITRE
            0,500 g              | 0.5    | GRAM
            33 cl                | 330    | MILLILITRE
            2,5 dl               | 250    | MILLILITRE
            750 mg               | 0.75   | GRAM
            10 Stück             | 10     | PIECE
            250 g / 8.8 oz       | 250    | GRAM
            8.8 oz (250 g)       | 250    | GRAM
            Inhalt: 500 g        | 500    | GRAM
            330.00 ml            | 330    | MILLILITRE
            """)
    void anAmountWithAKnownMeasure_isRead(String text, BigDecimal amount, ShippedUnit unit) {
        assertThat(ContentText.read(text)).hasValueSatisfying(content -> {
            assertThat(content.amount()).isEqualByComparingTo(amount);
            assertThat(content.unit()).isEqualTo(unit);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "eine Packung", "8.8 oz", "0 g", "500", "g", "12 Gläser", "999 x 999 x 999 kg",
            "0,0001 mg"})
    void anythingElse_givesNoAmount(String text) {
        assertThat(ContentText.read(text)).isEmpty();
    }

    @ParameterizedTest // an endless text is no way to keep the server busy
    @ValueSource(ints = {10_000, 1_000_000})
    void aLongText_isCutOff(int length) {
        assertThat(ContentText.read("1".repeat(length) + " g")).isEmpty();
    }
}
