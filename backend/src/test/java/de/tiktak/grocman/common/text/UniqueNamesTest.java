package de.tiktak.grocman.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Comparison keys of names that must be unique: case and accents ignored, the same on every database. */
class UniqueNamesTest {

    @Test
    void caseAccentsAndWhitespace_areIgnored() {
        assertThat(UniqueNames.comparisonKey("Gäste")).isEqualTo("gaste");
        assertThat(UniqueNames.comparisonKey("  GÄSTE ")).isEqualTo("gaste");
        assertThat(UniqueNames.comparisonKey("Crème\tbrûlée   Fan")).isEqualTo("creme brulee fan");
        assertThat(UniqueNames.comparisonKey("Straße")).isEqualTo(UniqueNames.comparisonKey("STRASSE"));
        assertThat(UniqueNames.comparisonKey("ﬁle")).isEqualTo("file");
    }

    @Test
    void differentNames_stayDifferent() {
        assertThat(UniqueNames.comparisonKey("Gäste")).isNotEqualTo(UniqueNames.comparisonKey("Gast"));
        assertThat(UniqueNames.comparisonKey("a b")).isNotEqualTo(UniqueNames.comparisonKey("ab"));
    }

    @Test // N1: keys are printable ASCII; what collations ignore or equate is escaped, so it stays different
    void keys_arePrintableAscii() {
        assertThat(UniqueNames.comparisonKey("j\u00F8rg")).isEqualTo("j{f8}rg");
        assertThat(UniqueNames.comparisonKey("\u0141ukasz")).isEqualTo("{142}ukasz");
        assertThat(UniqueNames.comparisonKey("z\u200Bw")).isEqualTo("z{200b}w");
        assertThat(UniqueNames.comparisonKey("z\u00ADw")).isEqualTo("z{ad}w");
        assertThat(UniqueNames.comparisonKey("smile\uD83D\uDE00")).isEqualTo("smile{1f600}");
        assertThat(UniqueNames.comparisonKey("a\u0000b")).isEqualTo("a{0}b");
        assertThat(UniqueNames.comparisonKey("İstanbul")).isEqualTo("istanbul");
        assertThat(List.of("j\u00F8rg", "\u0111", "x\u200Bx", "\u304C", "Иван", "{f8}", "~{}"))
                .map(UniqueNames::comparisonKey).allMatch(key -> key.chars().allMatch(c -> c >= 0x20 && c <= 0x7E));
    }

    @Test // N1: the escape delimiters themselves are escaped, so no input can imitate an escape
    void escapes_cannotBeImitated() {
        assertThat(UniqueNames.comparisonKey("j{f8}rg")).isEqualTo("j{7b}f8{7d}rg")
                .isNotEqualTo(UniqueNames.comparisonKey("j\u00F8rg"));
    }

    @Test // N1: only Latin-style accents are removed; marks of other scripts keep names apart
    void marksOfOtherScripts_stayDistinct() {
        assertThat(UniqueNames.comparisonKey("\u304C")).isNotEqualTo(UniqueNames.comparisonKey("\u304B"));
        assertThat(UniqueNames.comparisonKey("\u0915\u093F")).isNotEqualTo(UniqueNames.comparisonKey("\u0915"));
        assertThat(UniqueNames.comparisonKey("e\u0323\u0302")).isEqualTo("e");
    }

    @Test // N1: the key fits its column, or the name is refused before it reaches the database
    void keyLength_isBounded() {
        assertThat(UniqueNames.keyFits("x".repeat(UniqueNames.KEY_MAX_LENGTH))).isTrue();
        assertThat(UniqueNames.keyFits("x".repeat(UniqueNames.KEY_MAX_LENGTH + 1))).isFalse();
        assertThat(UniqueNames.keyFits("\uFDFA".repeat(5))).isFalse(); // one character, 18 escaped code points
    }

    @Test
    void displayName_keepsWhatWasTypedTrimmed() {
        assertThat(UniqueNames.displayName("  Gäste  Zimmer ")).isEqualTo("Gäste  Zimmer");
    }
}
