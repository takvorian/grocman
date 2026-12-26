package de.tiktak.grocman.label.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/** The embedded font of the labels (FM-QR-3): what it can print and how wide it is. */
class LabelFontTest {

    private final LabelFont font = new LabelFont();

    @Test // FM-QR-3: umlauts and other European letters and symbols are printed as they are
    void europeanTexts_arePrintable() {
        String text = "Müßli Öl 50 % · Crème fraîche ½ l – Żurek, Skyr ð, Φέτα, Борщ 5 € „süß“ …";
        assertThat(font.printable(text)).isEqualTo(text);
    }

    @Test // FM-QR-3: decomposed letters are composed, special spaces become plain ones
    void texts_areNormalised() {
        assertThat(font.printable(" Mu\u0308sli\u00A0\u2009pur ")).isEqualTo("Müsli pur");
    }

    @Test // FM-QR-3: a character the font lacks is marked, not dropped, and does not fail the print
    void missingCharacters_areReplaced() {
        assertThat(font.printable("Nori \u6D77\u82D4 \uD83C\uDF63")).isEqualTo("Nori \uFFFD\uFFFD \uFFFD");
    }

    @Test
    void width_growsWithTheFontSize() {
        assertThat(font.width("", 7)).isZero();
        assertThat(font.width("Linsen", 14)).isCloseTo(2 * font.width("Linsen", 7), within(1e-9)).isPositive();
    }
}
