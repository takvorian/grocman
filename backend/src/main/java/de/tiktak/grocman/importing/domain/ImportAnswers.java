package de.tiktak.grocman.importing.domain;

import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The answers to the questions of the stages. A preview only collects the questions and goes on with the proposals; a
 * run never goes on with a guess: a missing or unusable answer is an error, which refuses the stage. Answers to
 * questions that are not asked any more decide nothing and are ignored.
 */
final class ImportAnswers {

    private final @Nullable Map<String, String> byKey;

    private ImportAnswers(@Nullable Map<String, String> byKey) {
        this.byKey = byKey;
    }

    static ImportAnswers ofPreview() {
        return new ImportAnswers(null);
    }

    static ImportAnswers of(Map<String, String> byKey) {
        return new ImportAnswers(Map.copyOf(byKey));
    }

    /** @return what counts; {@code null} when nothing does: an unanswered question, or none to propose in a preview */
    @Nullable String ask(ImportQuestion question, StageReport report) {
        report.ask(question);
        if (byKey == null) {
            return question.proposal();
        }
        String answer = byKey.get(question.key());
        if (answer == null && !question.required()) {
            return question.proposal();
        }
        ImportArgument label = ImportQuestionCode.valueOf(question.code()).label();
        SourceRef record = new SourceRef(question.entity(), question.externalId(), question.recordName());
        if (answer == null) {
            report.say(record, ImportMessageCode.ANSWER_MISSING, label);
            return null;
        }
        if (!question.isAnsweredBy(answer)) {
            report.say(record, ImportMessageCode.ANSWER_NOT_USABLE, label, ImportArgument.text(answer));
            return null;
        }
        return answer.strip();
    }
}
