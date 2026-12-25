package de.tiktak.grocman.label.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Lines with right-to-left characters in the order they stand on paper (FM-QR-3). */
class VisualOrderTest {

    private static final LabelFont FONT = new LabelFont();

    private static String printed(String line) {
        return VisualOrder.of(line, VisualOrder.isRightToLeft(line), FONT);
    }

    @Test // FM-QR-3
    void leftToRightText_staysAsItIs() {
        assertThat(printed("Müsli 500 g (Bio)…")).isEqualTo("Müsli 500 g (Bio)…");
        assertThat(printed("")).isEmpty();
        assertThat(printed("500 (3)")).isEqualTo("500 (3)");
    }

    @Test // FM-QR-3: the first Hebrew letter stands at the right end
    void hebrew_isReversed() {
        assertThat(printed("שלום עולם")).isEqualTo("םלוע םולש");
    }

    @Test // FM-QR-3: the ellipsis ends the text in reading direction, here at the left
    void ellipsis_standsAtTheEndOfTheText() {
        assertThat(printed("שלום עו…")).isEqualTo("…וע םולש");
        assertThat(printed("Milk חלב…")).isEqualTo("Milk בלח…");
        assertThat(VisualOrder.of("500…", true, FONT)).as("a line of numbers in a Hebrew text").isEqualTo("…500");
    }

    @Test // FM-QR-3: numbers and Latin words inside keep their own direction
    void mixedLines_keepNumbersReadable() {
        assertThat(printed("חלב 500")).isEqualTo("500 בלח");
        assertThat(printed("חלב Bio 3%")).isEqualTo("Bio 3% בלח");
        assertThat(printed("Milk חלב 12")).isEqualTo("Milk 12 בלח");
    }

    @Test // FM-QR-3: brackets still open and close around their content
    void brackets_areMirrored() {
        assertThat(printed("חלב (טרי)")).isEqualTo("(ירט) בלח");
    }

    @Test // FM-QR-3: Hebrew and Arabic marks lie right of the pen, so they are drawn before their letter
    void combiningMarks_areDrawnBeforeTheirLetter() {
        assertThat(printed("ש\u05B8\u05C1לו\u05B9ם")).isEqualTo("ם\u05B9ול\u05B8\u05C1ש");
        assertThat(printed("ح\u064Eل\u0651\u064E")).isEqualTo("\u0651\u064Eل\u064Eح");
    }

    @Test // FM-QR-3: marks of Latin letters lie left of the pen: after their letter, also inside a Hebrew line
    void latinMarks_areDrawnAfterTheirLetter() {
        assertThat(printed("q\u0323a")).isEqualTo("q\u0323a");
        assertThat(printed("של q\u0323a")).isEqualTo("q\u0323a לש");
        assertThat(printed("ש\u0323ל")).as("a Latin mark on a Hebrew letter").isEqualTo("לש\u0323");
    }

    @Test // FM-QR-3: known limit: Arabic letters come in the right order but not joined
    void arabic_isReversedButNotJoined() {
        assertThat(printed("حليب")).isEqualTo("بيلح");
    }
}
