package de.tiktak.grocman.importing.domain;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Something the source does not know and the user is asked (W26.3).
 *
 * @param subject what it is about, as the source names it now, in a form names are compared by: with the number of the
 *     record alone an answer given before could be about something else
 * @param code text {@code server.import.question.<code>}
 * @param choices for {@link ImportAnswerForm#CHOICE}
 * @param proposal absent when there is nothing sensible to propose
 * @param required {@code false}: without an answer the proposal counts
 * @param answeredBefore the proposal is the answer an earlier run was given
 * @param minimum with {@code maximum} for {@link ImportAnswerForm#WHOLE_NUMBER}
 * @param maxLength for {@link ImportAnswerForm#TEXT}
 */
public record ImportQuestion(ImportEntity entity, String externalId, String recordName, String subject,
        String code, List<ImportArgument> arguments, ImportAnswerForm form, List<ImportChoice> choices,
        @Nullable String proposal, boolean required, boolean answeredBefore, @Nullable Integer minimum,
        @Nullable Integer maximum, @Nullable Integer maxLength) {

    private static final Pattern WHOLE_NUMBER = Pattern.compile("[0-9]{1,9}");

    static ImportQuestion choice(SourceRef record, String subject, ImportQuestionCode code,
            List<ImportChoice> choices, Enum<?> proposal, boolean required, ImportArgument... arguments) {
        return new ImportQuestion(record.entity(), record.externalId(), record.name(), subject,
                code.name(), List.of(arguments), ImportAnswerForm.CHOICE, choices, proposal.name(), required, false,
                null, null, null);
    }

    static ImportQuestion choice(GrocyRecord record, ImportQuestionCode code, List<ImportChoice> choices,
            Enum<?> proposal, boolean required) {
        return choice(record.ref(), record.key(), code, choices, proposal, required);
    }

    /** Nothing sensible can be proposed. */
    static ImportQuestion openChoice(SourceRef record, String subject, ImportQuestionCode code,
            List<ImportChoice> choices, ImportArgument... arguments) {
        return new ImportQuestion(record.entity(), record.externalId(), record.name(), subject,
                code.name(), List.of(arguments), ImportAnswerForm.CHOICE, choices, null, true, false, null, null, null);
    }

    static ImportQuestion text(GrocyRecord record, ImportQuestionCode code, @Nullable String proposal,
            int maxLength) {
        return new ImportQuestion(record.ref().entity(), record.ref().externalId(), record.ref().name(), record.key(),
                code.name(), List.of(), ImportAnswerForm.TEXT, List.of(), proposal, true, false, null, null, maxLength);
    }

    static ImportQuestion wholeNumber(GrocyRecord record, ImportQuestionCode code, int proposal, int minimum,
            int maximum) {
        return new ImportQuestion(record.ref().entity(), record.ref().externalId(), record.ref().name(), record.key(),
                code.name(), List.of(), ImportAnswerForm.WHOLE_NUMBER, List.of(), Integer.toString(proposal), true,
                false, minimum, maximum, null);
    }

    static List<ImportChoice> choicesOf(Enum<?>... values) {
        return Arrays.stream(values).map(ImportChoice::of).toList();
    }

    /** Names the question in the answer; the same in every preview and run as long as the source has the record. */
    public String key() {
        return entity + ":" + externalId + ":" + ImportQuestionCode.valueOf(code).question();
    }

    /** The question as it is asked again: the remembered answer counts unless another one is given. */
    ImportQuestion answeredBefore(String answer) {
        return new ImportQuestion(entity, externalId, recordName, subject, code, arguments, form, choices, answer,
                false, true, minimum, maximum, maxLength);
    }

    ImportArgument label() {
        return ImportQuestionCode.valueOf(code).label();
    }

    /** Whether the answer has the form asked for; rules between records are checked where they belong. */
    boolean isAnsweredBy(String answer) {
        return switch (form) {
            case CHOICE -> choices.stream().anyMatch(choice -> choice.choice().equals(answer));
            case TEXT -> !answer.isBlank() && (maxLength == null || answer.strip().length() <= maxLength);
            case WHOLE_NUMBER -> WHOLE_NUMBER.matcher(answer).matches() && isInRange(Integer.parseInt(answer));
        };
    }

    private boolean isInRange(int number) {
        return (minimum == null || number >= minimum) && (maximum == null || number <= maximum);
    }
}
