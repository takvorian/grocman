package de.tiktak.grocman.label.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Wrapping and cutting the text of a label (FM-QR-3); a line holds 10 characters here. */
class LabelTextTest {

    private static List<String> wrap(String text, int maxLines) {
        return LabelText.wrap(text, maxLines, line -> line.length() <= 10);
    }

    @Test // FM-QR-3
    void textThatFits_staysOnOneLine() {
        assertThat(wrap("Mung Dal", 2)).containsExactly("Mung Dal");
        assertThat(wrap("0123456789", 1)).containsExactly("0123456789");
        assertThat(wrap("", 2)).isEmpty();
    }

    @Test // FM-QR-3: broken at spaces, as few lines as possible
    void longText_isWrappedAtSpaces() {
        assertThat(wrap("Rote Linsen geschält", 3)).containsExactly("Rote", "Linsen", "geschält");
        assertThat(wrap("Penne rot Vollkorn", 3)).containsExactly("Penne rot", "Vollkorn");
        assertThat(wrap("0123456789 abc", 2)).containsExactly("0123456789", "abc");
    }

    @Test // FM-QR-3: what is left after the last line is cut with an ellipsis that fits the line
    void tooLongText_isCutOnTheLastLine() {
        assertThat(wrap("Penne rot Vollkorn Bio", 2)).containsExactly("Penne rot", "Vollkorn…");
        assertThat(wrap("Kichererbsen", 1)).containsExactly("Kichererb…");
        assertThat(wrap("abcdefgh ijkl", 1)).containsExactly("abcdefgh…");
    }

    @Test // FM-QR-3: a word longer than the line breaks where the line ends
    void longWord_isBroken() {
        assertThat(wrap("Vollkornspaghetti", 2)).containsExactly("Vollkornsp", "aghetti");
        assertThat(wrap("Bio Vollkornspaghetti", 3)).containsExactly("Bio", "Vollkornsp", "aghetti");
    }

    @Test // FM-QR-3: a character made of two code units is never torn apart
    void surrogatePairs_stayWhole() {
        String wide = "\uD835\uDC00".repeat(8);
        assertThat(LabelText.wrap(wide, 2, line -> line.length() <= 5)).containsExactly("\uD835\uDC00".repeat(2),
                "\uD835\uDC00".repeat(2) + "…");
    }

    @Test // FM-QR-3: no line is wider than allowed: where not even one character fits, the text ends
    void characterWiderThanTheLine_endsTheText() {
        assertThat(LabelText.wrap("abcW def", 3, line -> !line.contains("W") && line.length() <= 3))
                .containsExactly("abc", "…");
        assertThat(LabelText.wrap("W", 1, line -> !line.contains("W"))).containsExactly("…");
        assertThat(LabelText.wrap("ab", 3, line -> false)).isEmpty();
        assertThat(LabelText.wrap("ab", 1, line -> false)).isEmpty();
    }
}
