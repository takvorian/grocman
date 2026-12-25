package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** FM-BC-2: the content of a package read from its text; a wrong amount is worse than none (W05.3). */
class ContentTextTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            500 g                     | 500    | GRAM
            500g                      | 500    | GRAM
            1 000 g                   | 1000   | GRAM
            1.500 kg                  | 1.5    | KILOGRAM
            1,5 KG                    | 1.5    | KILOGRAM
            0.250 l                   | 0.25   | LITRE
            1.000 l                   | 1      | LITRE
            0,500 g                   | 0.5    | GRAM
            33 cl                     | 330    | MILLILITRE
            2,5 dl                    | 250    | MILLILITRE
            750 mg                    | 0.75   | GRAM
            330.00 ml                 | 330    | MILLILITRE
            10 Stück                  | 10     | PIECE
            10 St.                    | 10     | PIECE
            12 pcs                    | 12     | PIECE
            """)
    void aSingleAmount_isRead(String text, BigDecimal amount, ShippedUnit unit) {
        assertRead(text, amount, unit);
    }

    @ParameterizedTest // three digits after a separator: decimals or thousands, whichever is a plausible package
    @CsvSource(delimiter = '|', textBlock = """
            453.592 g                 | 453.592 | GRAM
            453,592 g                 | 453.592 | GRAM
            50.001 g                  | 50.001  | GRAM
            1.250 mg                  | 1.25    | GRAM
            1.000 kg                  | 1       | KILOGRAM
            12,500 kg                 | 12.5    | KILOGRAM
            1.500 l                   | 1.5     | LITRE
            1,000 l                   | 1       | LITRE
            6 x 1.500 l               | 9       | LITRE
            330.000 ml                | 330     | MILLILITRE
            10.000 dl                 | 1000    | MILLILITRE
            75.000 cl                 | 750     | MILLILITRE
            1.500 Stück               | 1500    | PIECE
            1.000 Stück               | 1000    | PIECE
            10,000 pcs                | 10000   | PIECE
            17.637 oz / 500 g         | 500     | GRAM
            0,750 g                   | 0.75    | GRAM
            1234.567 g                | 1234.567 | GRAM
            """)
    void aSeparatorBeforeThreeDigits_isReadByTheSizeOfAPackage(String text, BigDecimal amount, ShippedUnit unit) {
        assertRead(text, amount, unit);
    }

    @ParameterizedTest // both readings are packages, or none is; pieces have no decimals
    @ValueSource(strings = {"1.500 g", "1.000 g", "1,000 ml", "50.000 g", "20 x 1.750 g", "1.000 cl",
            "12.000 Stück", "20.000 Stück", "25,000 pcs", "50.000 St", "60.500 Stück", "100.000 Stück", "0.500 Stück",
            "1000.000 Stück", "60.000 kg", "100,000 l"})
    void aSeparatorThatCanMeanBoth_givesNoAmount(String text) {
        assertThat(ContentText.read(text)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            6 x 0,33 l                | 1.98   | LITRE
            6 X 0,33 L                | 1.98   | LITRE
            6x330ml                   | 1980   | MILLILITRE
            4 × 125 g                 | 500    | GRAM
            3 * 80 g                  | 240    | GRAM
            2 x 3 x 100 g             | 600    | GRAM
            100 g x 4                 | 400    | GRAM
            100gx4                    | 400    | GRAM
            0,33 L X 6                | 1.98   | LITRE
            2 x 10 Stück              | 20     | PIECE
            1 x 500 g                 | 500    | GRAM
            """)
    void severalPackages_areMultipliedInBothOrders(String text, BigDecimal amount, ShippedUnit unit) {
        assertRead(text, amount, unit);
    }

    @ParameterizedTest // stated twice: only when both say the same
    @CsvSource(delimiter = '|', textBlock = """
            250 g / 8.8 oz            | 250    | GRAM
            8.8 oz (250 g)            | 250    | GRAM
            NET WT 17.6 OZ (1.1 LB) 500 g | - | -
            17.6 oz / 1.1 lb / 500 g  | 500    | GRAM
            16.9 fl. oz. (500 ml)     | 500    | MILLILITRE
            6 x 0,33 l = 1,98 l       | 1.98   | LITRE
            1,5 kg (3 x 500 g)        | 1.5    | KILOGRAM
            1 l (1000 ml)             | 1      | LITRE
            500 g (2 x 200 g)         | -      | -
            250 g / 16 oz             | -      | -
            500 ml = 515 g            | -      | -
            10 Stück (500 g)          | -      | -
            """)
    void aContentStatedTwice_mustAgree(String text, String amount, String unit) {
        if (amount.equals("-")) {
            assertThat(ContentText.read(text)).isEmpty();
        } else {
            assertRead(text, new BigDecimal(amount), ShippedUnit.valueOf(unit));
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Inhalt: 500 g             | 500    | GRAM
            Nettofüllmenge 400 g      | 400    | GRAM
            Net weight: 12 g          | 12     | GRAM
            500 g ℮                   | 500    | GRAM
            500 g e                   | 500    | GRAM
            ℮ 750 ml                  | 750    | MILLILITRE
            250 g Packung             | 250    | GRAM
            0,7 l Flasche             | 0.7    | LITRE
            2 x 330 ml can            | 660    | MILLILITRE
            """)
    void wordsThatChangeNothing_areIgnored(String text, BigDecimal amount, ShippedUnit unit) {
        assertRead(text, amount, unit);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1/2 l", "½ l", "1 1/2 l", "1½ kg", "10-12 St", "10 – 12 Stück", "400 bis 500 g",
            "ca. 500 g", "etwa 500 g", "approx. 500 g", "mind. 500 g", "> 500 g", "~500 g", "500 g + 100 g gratis",
            "500 g + 20 %", "400 g (Abtropfgewicht 240 g)", "Abtropfgewicht: 240 g", "240 g abgetropft",
            "400 g, drained 240 g",
            "2 Packungen à 250 g", "12 Stück à 50 g", "2 Packungen 500 g", "500 g für 4 Portionen", "4 Portionen",
            "0,7 l 40 % vol", "2,5 Stück", "330 ml cans", "500 g / Packung", "100 g x", "x 100 g", "100 g x 4 g",
            "6 x 0,33", "5 l Wasser ergibt 6 l", "-500 g", "1.5.2 kg", "1.000.000 g"})
    void aTextNotUnderstoodCompletely_givesNoAmount(String text) {
        assertThat(ContentText.read(text)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "eine Packung", "8.8 oz", "0 g", "0 x 500 g", "500", "g", "/", "()", "12 Gläser",
            "999 x 999 x 999 kg", "0,0001 mg"})
    void anythingElse_givesNoAmount(String text) {
        assertThat(ContentText.read(text)).isEmpty();
    }

    @ParameterizedTest // a text of the greatest length may have been cut off; an endless one keeps no server busy
    @ValueSource(ints = {100, 10_000, 1_000_000})
    void aLongText_givesNoAmount(int length) {
        assertThat(ContentText.read("500 g" + " ".repeat(length - 5))).isEmpty();
        assertThat(ContentText.read("1".repeat(length) + " g")).isEmpty();
    }

    private static void assertRead(String text, BigDecimal amount, ShippedUnit unit) {
        assertThat(ContentText.read(text)).hasValueSatisfying(content -> {
            assertThat(content.amount()).isEqualByComparingTo(amount);
            assertThat(content.unit()).isEqualTo(unit);
        });
    }
}
