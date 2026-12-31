package de.tiktak.grocman.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.barcode.domain.SecretMask;
import de.tiktak.grocman.common.text.UniqueNames;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;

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

    @Test // FM-IMP-5: the log keeps arguments of arguments, and reads what was noted before there were any
    void arguments_areReadAsTheyWereNoted() {
        MessageArguments stored = new MessageArguments(JsonMapper.builder().build());
        List<ImportArgument> arguments = List.of(ImportArgument.key("server.validation.X",
                List.of(ImportArgument.number(3), ImportArgument.text("a"))), ImportArgument.text("b"));

        assertThat(stored.read(stored.write(arguments))).isEqualTo(arguments);
        assertThat(stored.read("[{\"kind\":\"TEXT\",\"text\":\"b\"}]")).containsExactly(ImportArgument.text("b"));
        assertThat(stored.read(stored.write(List.of(ImportArgument.date(LocalDate.of(2027, 5, 1))))))
                .containsExactly(new ImportArgument(ImportArgument.Kind.DATE, "2027-05-01", List.of()));
    }

    private static final GrocyRecord UNIT = unit("Netz");
    private static final ImportQuestion NUMBER = ImportQuestion.wholeNumber(UNIT, ImportQuestionCode.UNIT_DECIMALS,
            1, 0, 3);
    private static final ImportQuestion TEXT = ImportQuestion.text(UNIT, ImportQuestionCode.UNIT_PLURAL, null, 5);
    private static final ImportQuestion CHOICE = ImportQuestion.choice(UNIT, ImportQuestionCode.LOCATION_TYPE,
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

        assertThat(ImportAnswers.ofPreview(Map.of()).ask(NUMBER, report)).isEqualTo("1");
        assertThat(ImportAnswers.ofPreview(Map.of()).ask(TEXT, report)).isNull();
        assertThat(report.questions()).containsExactly(NUMBER, TEXT);
        assertThat(report.hasErrors()).isFalse();
    }

    @Test // W26.3: a run never guesses
    void run_refusesMissingAndUnusableAnswers() {
        StageReport missing = report();
        assertThat(ImportAnswers.of(Map.of(), Map.of()).ask(NUMBER, missing)).isNull();
        assertThat(missing.notices()).extracting(ImportNotice::code).containsExactly("ANSWER_MISSING");
        assertThat(missing.hasErrors()).isTrue();

        StageReport unusable = report();
        assertThat(ImportAnswers.of(Map.of(), Map.of("UNIT:14:UNIT_DECIMALS", "9")).ask(NUMBER, unusable)).isNull();
        assertThat(unusable.notices()).extracting(ImportNotice::code).containsExactly("ANSWER_NOT_USABLE");

        StageReport fine = report();
        assertThat(ImportAnswers.of(Map.of(), Map.of("UNIT:14:UNIT_PLURAL", " abc ", "UNIT:99:UNIT_KIND", "x"))
                .ask(TEXT, fine)).isEqualTo("abc");
        assertThat(ImportAnswers.of(Map.of(), Map.of()).ask(CHOICE, fine)).isEqualTo("SKIP");
        assertThat(fine.hasErrors()).isFalse();
    }

    @Test // W26.3: an answer counts again until another one is given; one that no longer fits is asked for anew
    void rememberedAnswer_countsAgain() {
        Map<String, GivenAnswer> remembered = Map.of(NUMBER.key(), new GivenAnswer("netz", "2"),
                TEXT.key(), new GivenAnswer("netz", "abcdefgh"));
        StageReport preview = report();

        assertThat(ImportAnswers.ofPreview(remembered).ask(NUMBER, preview)).isEqualTo("2");
        assertThat(ImportAnswers.ofPreview(remembered).ask(TEXT, preview)).isNull();
        assertThat(ImportAnswers.ofPreview(remembered).ask(NUMBER, answer -> false, preview)).isEqualTo("1");
        assertThat(preview.questions()).containsExactly(NUMBER.answeredBefore("2"), TEXT, NUMBER);
        assertThat(preview.questions().getFirst()).satisfies(question -> {
            assertThat(question.answeredBefore()).isTrue();
            assertThat(question.required()).isFalse();
        });

        StageReport run = report();
        ImportAnswers silent = ImportAnswers.of(remembered, Map.of());
        assertThat(silent.ask(NUMBER, run)).isEqualTo("2");
        assertThat(silent.used()).isEmpty();
        ImportAnswers replacing = ImportAnswers.of(remembered, Map.of(NUMBER.key(), "3"));
        assertThat(replacing.ask(NUMBER, run)).isEqualTo("3");
        assertThat(replacing.used()).containsExactly(Map.entry(NUMBER.key(), new GivenAnswer("netz", "3")));
        assertThat(run.hasErrors()).isFalse();
    }

    @Test // FM-IMP-3: the number of a record can mean another one, for which nobody has answered
    void rememberedAnswer_isOfTheSubjectAskedAbout() {
        Map<String, GivenAnswer> remembered = Map.of(NUMBER.key(), new GivenAnswer("netz", "2"));
        ImportQuestion other = ImportQuestion.wholeNumber(unit("Kiste"), ImportQuestionCode.UNIT_DECIMALS, 1, 0, 3);
        ImportQuestion spelled = ImportQuestion.wholeNumber(unit("NETZ"), ImportQuestionCode.UNIT_DECIMALS, 1, 0, 3);
        StageReport run = report();

        assertThat(other.key()).isEqualTo(NUMBER.key());
        assertThat(ImportAnswers.of(remembered, Map.of()).ask(spelled, run)).isEqualTo("2");
        assertThat(run.hasErrors()).isFalse();
        assertThat(ImportAnswers.of(remembered, Map.of()).ask(other, run)).isNull();
        assertThat(run.hasErrors()).isTrue();
        assertThat(run.questions().getLast()).isEqualTo(other);
    }

    private static GrocyRecord unit(String name) {
        return new GrocyRecord(SourceRef.of(ImportEntity.UNIT, 14, name), name, UniqueNames.comparisonKey(name), null,
                true, new GrocyRow(14, JsonNodeFactory.instance.objectNode(), new SecretMask("k", Map.of())));
    }

    private static ImportNotice notice(ImportMessageCode code, int number) {
        return ImportNotice.of(code, ImportArgument.number(number));
    }

    @Test // W26.3: thousands of hints are not sent, and the weightiest are never the ones left out
    void preview_showsTheWeightiestHints() {
        List<ImportNotice> hints = new ArrayList<>();
        for (int number = 0; number < ImportPreview.MAX_HINTS; number++) {
            hints.add(notice(ImportMessageCode.MERGED_BY_NAME, number));
        }
        assertThat(ImportPreview.of(GrocyVersion.OLDEST, "", List.of(), hints, List.of())).satisfies(preview -> {
            assertThat(preview.hints()).isEqualTo(hints);
            assertThat(preview.omittedHints()).isZero();
        });
        hints.add(notice(ImportMessageCode.NAME_TAKEN, 1));
        hints.add(notice(ImportMessageCode.NAME_TAKEN, 2));
        hints.add(notice(ImportMessageCode.ANSWER_MISSING, 3));

        ImportPreview preview = ImportPreview.of(GrocyVersion.OLDEST, "", List.of(), hints, List.of());

        assertThat(preview.hints()).hasSize(ImportPreview.MAX_HINTS).startsWith(
                notice(ImportMessageCode.ANSWER_MISSING, 3), notice(ImportMessageCode.NAME_TAKEN, 1),
                notice(ImportMessageCode.NAME_TAKEN, 2), notice(ImportMessageCode.MERGED_BY_NAME, 0));
        assertThat(preview.omittedHints()).isEqualTo(3);
    }
}
