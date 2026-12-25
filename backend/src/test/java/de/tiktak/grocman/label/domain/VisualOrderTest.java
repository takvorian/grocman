package de.tiktak.grocman.label.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Lines with right-to-left characters in the order they stand on paper (FM-QR-3). */
class VisualOrderTest {

    private static String printed(String line) {
        return VisualOrder.of(line, VisualOrder.isRightToLeft(line));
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
        assertThat(VisualOrder.of("500…", true)).as("a line of numbers in a Hebrew text").isEqualTo("…500");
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

    @Test // FM-QR-3: a vowel point stays with its letter
    void combiningMarks_stayWithTheirLetter() {
        assertThat(printed("ש\u05B8ל")).isEqualTo("לש\u05B8");
    }

    @Test // FM-QR-3: known limit: Arabic letters come in the right order but not joined
    void arabic_isReversedButNotJoined() {
        assertThat(printed("حليب")).isEqualTo("بيلح");
    }
}
