package de.tiktak.grocman.importing.domain;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * The answers to the questions of the stages. A preview only collects the questions and goes on with the proposals; a
 * run never goes on with a guess: a missing or unusable answer is an error, which refuses the stage. An answer given to
 * an earlier run counts again for the same question about the same thing until another one is given. Answers to
 * questions that are not asked any more decide nothing and are ignored.
 */
final class ImportAnswers {

    private final Map<String, GivenAnswer> remembered;
    private final @Nullable Map<String, String> given;
    private final Map<String, GivenAnswer> used = new HashMap<>();

    private ImportAnswers(Map<String, GivenAnswer> remembered, @Nullable Map<String, String> given) {
        this.remembered = remembered;
        this.given = given;
    }

    /** @param remembered the answers of earlier runs */
    static ImportAnswers ofPreview(Map<String, GivenAnswer> remembered) {
        return new ImportAnswers(remembered, null);
    }

    static ImportAnswers of(Map<String, GivenAnswer> remembered, Map<String, String> given) {
        return new ImportAnswers(remembered, Map.copyOf(given));
    }

    /** The given answers that decided something: the ones to remember. */
    Map<String, GivenAnswer> used() {
        return Map.copyOf(used);
    }

    /** {@link #ask(ImportQuestion, Predicate, StageReport)} for a question without rules beyond its form. */
    @Nullable String ask(ImportQuestion question, StageReport report) {
        return ask(question, answer -> true, report);
    }

    /**
     * @param fits rules beyond the form of the question; an answer of an earlier run that breaks them is forgotten, for
     *     one given now the caller says what is wrong with it
     * @return what counts; {@code null} when nothing does: an unanswered question, or none to propose in a preview
     */
    @Nullable String ask(ImportQuestion question, Predicate<String> fits, StageReport report) {
        ImportQuestion asked = withEarlierAnswer(question, fits);
        report.ask(asked);
        String answer = given == null ? null : given.get(asked.key());
        if (answer == null && (given == null || !asked.required())) {
            return asked.proposal();
        }
        if (answer == null) {
            report.say(asked, ImportMessageCode.ANSWER_MISSING, asked.label());
            return null;
        }
        if (!asked.isAnsweredBy(answer)) {
            report.say(asked, ImportMessageCode.ANSWER_NOT_USABLE, asked.label(), ImportArgument.text(answer));
            return null;
        }
        used.put(asked.key(), new GivenAnswer(asked.subject(), answer.strip()));
        return answer.strip();
    }

    private ImportQuestion withEarlierAnswer(ImportQuestion question, Predicate<String> fits) {
        GivenAnswer earlier = remembered.get(question.key());
        return earlier != null && earlier.subject().equals(question.subject())
                && question.isAnsweredBy(earlier.answer()) && fits.test(earlier.answer())
                ? question.answeredBefore(earlier.answer()) : question;
    }
}
