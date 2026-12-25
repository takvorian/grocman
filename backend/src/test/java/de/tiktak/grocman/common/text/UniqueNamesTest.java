package de.tiktak.grocman.common.text;

import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import java.time.Duration;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import static org.assertj.core.api.Assertions.assertThat;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Comparison keys of names that must be unique: case and accents ignored, the same on every database. */
class UniqueNamesTest {

    private static final String FIELD = "name";
    private static final int MAX = 100;
    private static final int EXTREME = 10_000_000;
    /** Generous for a loaded machine, but days short of what quadratic effort needs. */
    private static final Duration LINEAR = Duration.ofSeconds(30);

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

    @Test // H-c: Greek final sigma is a case variant of sigma
    void finalSigma_isSigma() {
        assertThat(UniqueNames.comparisonKey("\u039F\u0394\u039F\u03A3"))
                .isEqualTo(UniqueNames.comparisonKey("\u03BF\u03B4\u03BF\u03C3"))
                .isEqualTo(UniqueNames.comparisonKey("\u03BF\u03B4\u03BF\u03C2"));
    }

    @Test // H-c: only accents on letters are removed; a mark on a symbol stays (≠ is not =)
    void marksOnSymbols_stay() {
        assertThat(UniqueNames.comparisonKey("\u2260")).isNotEqualTo(UniqueNames.comparisonKey("="));
        assertThat(UniqueNames.comparisonKey("1\u0301")).isNotEqualTo(UniqueNames.comparisonKey("1"));
        assertThat(UniqueNames.comparisonKey("e\u0301\u0300")).isEqualTo("e");
    }

    @Test // H-c: compatibility forms are folded on purpose
    void compatibilityForms_areFolded() {
        assertThat(UniqueNames.comparisonKey("\u017Fanft")).isEqualTo("sanft");
        assertThat(UniqueNames.comparisonKey("\uFF27\uFF41\uFF53\uFF54")).isEqualTo("gast");
        assertThat(UniqueNames.comparisonKey("Teil \u2163")).isEqualTo("teil iv");
    }

    @Test // H-b: every Unicode space and the ASCII white-space controls are white space, alike for display and key
    void whitespace_isTheSameForDisplayAndKey() {
        String name = "\u00A0\u3000G\u00E4ste\u2009\tZimmer\u202F ";
        assertThat(UniqueNames.displayName(name)).isEqualTo("G\u00E4ste\u2009\tZimmer");
        assertThat(UniqueNames.comparisonKey(name)).isEqualTo("gaste zimmer");
    }

    @Test // H-b: control, format, private-use, unassigned characters, lone surrogates and line separators are refused
    void invisibleAndBrokenCharacters_areRefused() {
        for (String name : List.of("a\u0000b", "a\uD800b", "\u200B\u200B\u200Bx", "a\u202Eb", "a\u2028b",
                "a\u2029b", "a\uE000b", "a\u0378b", "a\u00ADb", "a\u0007b")) {
            assertThatThrownBy(() -> UniqueNames.requireValidName(FIELD, name, MAX))
                    .as(name).isInstanceOfSatisfying(ValidationException.class, invalid ->
                            assertThat(invalid.getViolations()).containsExactly(
                                    new FieldViolation(FIELD, ErrorCodes.FIELD_NAME_INVALID_CHARACTER)));
        }
    }

    @Test // H-b: empty after trimming is REQUIRED; too long is NAME_TOO_LONG; ordinary names pass
    void requireValidName_checksPresenceAndLength() {
        assertThatThrownBy(() -> UniqueNames.requireValidName(FIELD, "\u00A0\u3000 ", MAX))
                .isInstanceOfSatisfying(ValidationException.class, invalid -> assertThat(invalid.getViolations())
                        .containsExactly(new FieldViolation(FIELD, ErrorCodes.FIELD_REQUIRED)));
        assertThatThrownBy(() -> UniqueNames.requireValidName(FIELD, "x".repeat(MAX + 1), MAX))
                .isInstanceOfSatisfying(ValidationException.class, invalid -> assertThat(invalid.getViolations())
                        .containsExactly(new FieldViolation(FIELD, ErrorCodes.FIELD_NAME_TOO_LONG)));
        assertThatThrownBy(() -> UniqueNames.requireValidName(FIELD, "\uFDFA".repeat(15), MAX))
                .isInstanceOf(ValidationException.class);
        UniqueNames.requireValidName(FIELD, " G\u00E4ste\u00A0Zimmer \uD83D\uDE00 ", MAX);
        UniqueNames.requireValidName(FIELD, "x".repeat(MAX), MAX);
    }

    @Test // review F6: free names have the same character rules, but only their own length counts
    void requireValidFreeName_checksCharactersAndLengthOnly() {
        String cyrillic = "\u0416".repeat(MAX);
        assertThatThrownBy(() -> UniqueNames.requireValidName(FIELD, cyrillic, MAX))
                .isInstanceOf(ValidationException.class);
        UniqueNames.requireValidFreeName(FIELD, cyrillic, MAX);
        UniqueNames.requireValidFreeName(FIELD, "\uFDFA".repeat(MAX), MAX);

        assertThatThrownBy(() -> UniqueNames.requireValidFreeName(FIELD, cyrillic + "x", MAX))
                .isInstanceOfSatisfying(ValidationException.class, invalid -> assertThat(invalid.getViolations())
                        .containsExactly(new FieldViolation(FIELD, ErrorCodes.FIELD_NAME_TOO_LONG)));
        assertThatThrownBy(() -> UniqueNames.requireValidFreeName(FIELD, " \u3000", MAX))
                .isInstanceOfSatisfying(ValidationException.class, invalid -> assertThat(invalid.getViolations())
                        .containsExactly(new FieldViolation(FIELD, ErrorCodes.FIELD_REQUIRED)));
        for (String name : List.of("a\u200Bb", "a\uE000b", "a\uD800b", "a\u2028b", "a\u0007b")) {
            assertThatThrownBy(() -> UniqueNames.requireValidFreeName(FIELD, name, MAX))
                    .as(name).isInstanceOfSatisfying(ValidationException.class, invalid ->
                            assertThat(invalid.getViolations()).containsExactly(
                                    new FieldViolation(FIELD, ErrorCodes.FIELD_NAME_INVALID_CHARACTER)));
        }
    }

    @Test // H-b: white space is trimmed at both ends whatever it is; nothing but white space is blank
    void isBlank_knowsTheWhitespaceOfNames() {
        for (String space : List.of(" ", "\t", "\n", "\u000B", "\f", "\r", "\u00A0", "\u1680", "\u2003", "\u202F",
                "\u205F", "\u3000")) {
            assertThat(UniqueNames.displayName(space + "a" + space + "b" + space)).isEqualTo("a" + space + "b");
            assertThat(UniqueNames.isBlank(space + " ")).isTrue();
        }
        for (String text : List.of("\u0085", "\u200B", "\u2028", "\u0000", "x")) {
            assertThat(UniqueNames.displayName(" " + text + " ")).isEqualTo(text);
            assertThat(UniqueNames.isBlank(" " + text)).isFalse();
        }
        assertThat(UniqueNames.isBlank("")).isTrue();
        assertThat(UniqueNames.displayName(" \t ")).isEmpty();
    }

    @ParameterizedTest // W06.5: a text of 10 million characters is refused at once; quadratic effort would take days
    @MethodSource("extremeTexts")
    void extremeTexts_areJudgedInLinearTime(String description, String text, String code) {
        assertTimeoutPreemptively(LINEAR, () -> {
            assertThat(UniqueNames.displayName(text)).as(description).hasSizeLessThanOrEqualTo(text.length());
            for (ThrowingCallable check : List.<ThrowingCallable>of(
                    () -> UniqueNames.requireValidName(FIELD, text, MAX),
                    () -> UniqueNames.requireValidFreeName(FIELD, text, MAX))) {
                assertThatThrownBy(check).as(description).isInstanceOfSatisfying(ValidationException.class,
                        invalid -> assertThat(invalid.getViolations()).containsExactly(
                                new FieldViolation(FIELD, code)));
            }
        });
    }

    private static Stream<Arguments> extremeTexts() {
        return Stream.of(
                Arguments.of("inner spaces", "x" + " ".repeat(EXTREME) + "x", ErrorCodes.FIELD_NAME_TOO_LONG),
                Arguments.of("nothing but spaces", "\u00A0".repeat(EXTREME), ErrorCodes.FIELD_REQUIRED),
                Arguments.of("a character with a long key", "\uFDFA".repeat(EXTREME), ErrorCodes.FIELD_NAME_TOO_LONG),
                Arguments.of("apostrophes", "'".repeat(EXTREME), ErrorCodes.FIELD_NAME_TOO_LONG),
                Arguments.of("tabs", "x" + "\t".repeat(EXTREME) + "x", ErrorCodes.FIELD_NAME_TOO_LONG),
                Arguments.of("accents", "a" + "\u0301\u0323".repeat(EXTREME / 2), ErrorCodes.FIELD_NAME_TOO_LONG));
    }

    @Test // W06.5: surrounding and inner white space of any length costs linear time, also in the key
    void longWhitespace_isTrimmedAndCollapsedInLinearTime() {
        String spaces = " ".repeat(EXTREME / 2);
        assertTimeoutPreemptively(LINEAR, () -> {
            UniqueNames.requireValidName(FIELD, spaces + "x" + spaces, MAX);
            assertThat(UniqueNames.displayName(spaces + "x" + spaces)).isEqualTo("x");
            assertThat(UniqueNames.comparisonKey(spaces + "x" + spaces + "y" + spaces)).isEqualTo("x y");
        });
    }
}
