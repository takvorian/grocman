package de.tiktak.grocman.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Q-I18N-5: placeholders and valid text patterns. */
class TextPatternTest {

    @ParameterizedTest
    @ValueSource(strings = {"plain", "{0} of {1}", "{10}", "It's {0}'s turn", "''{0}''", "a = b : c \\ d", ""})
    void validPatterns(String text) {
        assertThat(TextPattern.isValid(text)).isTrue();
    }

    @ParameterizedTest // a stray brace would break the web client's message compiler
    @ValueSource(strings = {"{", "}", "a { b", "{0", "0}", "{name}", "{ 0 }", "{01}", "{-1}", "{{0}}", "{0}}"})
    void invalidPatterns(String text) {
        assertThat(TextPattern.isValid(text)).isFalse();
    }

    @ParameterizedTest // M1-B0 (5), Q-I18N: texts are never blank, also not when only invisible characters remain
    @ValueSource(strings = {"", " ", "\t\n", "\u00A0", "\u2003\u3000", "\u200B", "\u200B\u200C\u200D", "\u2060",
        "\uFEFF", "\u200E\u200F", "\u202A\u202C", "\u00AD", "\u0007", "\u034F", "\u3164", "\uFFA0", "\uFE0F",
        "\u180E", "\uDB40\uDC20", "\uDB40\uDD00", " \u200B\u00A0 "})
    void blankTexts(String text) {
        assertThat(TextPattern.isBlank(text)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", " a ", "\u200Bx", ".", "{0}", "\u00E4", "\u0301", "\uD83D\uDE00", "\u2800x"})
    void visibleTexts(String text) {
        assertThat(TextPattern.isBlank(text)).isFalse();
    }

    @Test
    void placeholders_areTheIndexes() {
        assertThat(TextPattern.placeholders("{1} and {0} and {1}")).containsExactly(0, 1);
        assertThat(TextPattern.placeholders("none")).isEmpty();
        assertThat(TextPattern.describe(Set.of(1, 0))).isEqualTo("{0}, {1}");
    }

    @Test // the resolver's behaviour with quotes and stray braces: literal, nothing fails
    void fill_replacesLiterallyWithoutQuotingRules() {
        assertThat(TextPattern.fill("It's {0}'s '{1}'", "Ann", "x")).isEqualTo("It's Ann's 'x'");
        assertThat(TextPattern.fill("a { b {0}", "$1\\")).isEqualTo("a { b $1\\");
        assertThat(TextPattern.fill("{0} {1}", "only")).isEqualTo("only {1}");
        assertThat(TextPattern.fill("{0}")).isEqualTo("{0}");
    }
}
