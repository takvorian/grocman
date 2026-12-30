package de.tiktak.grocman.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** FM-IMP-2, FM-IMP-3, FM-IMP-5: versions, texts for the log, answers. */
class ImportBuildingBlocksTest {

    private static final SourceRef RECORD = SourceRef.of(ImportEntity.UNIT, 14, "Netz");

    @ParameterizedTest // FM-IMP-2: 4.0.0 and later
    @CsvSource({"3.3.2,false,false", "4.0.0,true,false", "4.7.1,true,false", "4.8.0,true,false", "4.8.1,true,true",
        "5.0,true,true", "v4.10.0,true,true", "4.9.0-beta,true,true"})
    void version_isSupportedOrNewer(String text, boolean supported, boolean newer) {
        GrocyVersion version = GrocyVersion.parse(text).orElseThrow();

        assertThat(version.isSupported()).isEqualTo(supported);
        assertThat(version.isNewerThanTested()).isEqualTo(newer);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "four", "4", "4.x", "99999999999.1.1"})
    void unreadableVersion_isNone(String text) {
        assertThat(GrocyVersion.parse(text)).isEmpty();
    }

    @Test // FM-IMP-5: what is logged can be stored by every database
    void logText_isStorableAndShort() {
        assertThat(LogText.shortened("a\u0000b\nc\uD800d")).isEqualTo("a\uFFFDb\uFFFDc\uFFFDd");
        assertThat(LogText.shortened("x".repeat(250))).hasSize(250);
        assertThat(LogText.shortened("x".repeat(251))).hasSize(250).endsWith("x\u2026");
        assertThat(LogText.shortened("\uD83E\uDD55".repeat(200))).hasSizeLessThanOrEqualTo(250).endsWith("\u2026")
                .doesNotContain("\uFFFD");
        assertThat(LogText.cut("ab\uD83E\uDD55", 3)).isEqualTo("ab");
        assertThat(LogText.storable("a\u0000b\uDC00c")).isEqualTo("abc");
    }

    @Test // FM-IMP-5: numbers without trailing zeros and exponent
    void argument_writesNumbersPlainly() {
        assertThat(ImportArgument.number(new BigDecimal("1E+3")).text()).isEqualTo("1000");
        assertThat(ImportArgument.number(new BigDecimal("0.500000")).text()).isEqualTo("0.5");
        assertThat(ImportArgument.number(new BigDecimal("0.000")).text()).isEqualTo("0");
    }

    private static final ImportQuestion NUMBER = ImportQuestion.wholeNumber(RECORD, ImportQuestionCode.UNIT_DECIMALS,
            1, 0, 3);
    private static final ImportQuestion TEXT = ImportQuestion.text(RECORD, ImportQuestionCode.UNIT_PLURAL, null, 5);
    private static final ImportQuestion CHOICE = ImportQuestion.choice(RECORD, ImportQuestionCode.LOCATION_TYPE,
            ImportQuestion.choicesOf(ImportBehaviour.values()), ImportBehaviour.SKIP, false);

    @Test // W26.3: the form of an answer
    void answer_hasTheFormOfItsQuestion() {
        assertThat(List.of("0", "3")).allMatch(NUMBER::isAnsweredBy);
        assertThat(List.of("4", "-1", "1.5", "", "x", "9999999999")).noneMatch(NUMBER::isAnsweredBy);
        assertThat(List.of("Netze", " a ")).allMatch(TEXT::isAnsweredBy);
        assertThat(List.of(" ", "", "Netzen")).noneMatch(TEXT::isAnsweredBy);
        assertThat(CHOICE.isAnsweredBy("UPDATE")).isTrue();
        assertThat(CHOICE.isAnsweredBy("update")).isFalse();
    }

    private static StageReport report() {
        return new StageReport(List.of(ImportEntity.UNIT));
    }

    @Test // W26.3: a preview asks and goes on with the proposal
    void preview_takesTheProposal() {
        StageReport report = report();

        assertThat(ImportAnswers.ofPreview().ask(NUMBER, report)).isEqualTo("1");
        assertThat(ImportAnswers.ofPreview().ask(TEXT, report)).isNull();
        assertThat(report.questions()).containsExactly(NUMBER, TEXT);
        assertThat(report.hasErrors()).isFalse();
    }

    @Test // W26.3: a run never guesses
    void run_refusesMissingAndUnusableAnswers() {
        StageReport missing = report();
        assertThat(ImportAnswers.of(Map.of()).ask(NUMBER, missing)).isNull();
        assertThat(missing.notices()).extracting(ImportNotice::code).containsExactly("ANSWER_MISSING");
        assertThat(missing.hasErrors()).isTrue();

        StageReport unusable = report();
        assertThat(ImportAnswers.of(Map.of("UNIT:14:UNIT_DECIMALS", "9")).ask(NUMBER, unusable)).isNull();
        assertThat(unusable.notices()).extracting(ImportNotice::code).containsExactly("ANSWER_NOT_USABLE");

        StageReport fine = report();
        assertThat(ImportAnswers.of(Map.of("UNIT:14:UNIT_PLURAL", " abc ", "UNIT:99:UNIT_KIND", "x"))
                .ask(TEXT, fine)).isEqualTo("abc");
        assertThat(ImportAnswers.of(Map.of()).ask(CHOICE, fine)).isEqualTo("SKIP");
        assertThat(fine.hasErrors()).isFalse();
    }
}
