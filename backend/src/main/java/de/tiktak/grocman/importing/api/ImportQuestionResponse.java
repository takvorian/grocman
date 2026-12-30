package de.tiktak.grocman.importing.api;

import de.tiktak.grocman.importing.domain.ImportAnswerForm;
import de.tiktak.grocman.importing.domain.ImportEntity;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Something the source does not know (W26.3).
 *
 * @param key names the question in the answer
 * @param code the kind of question, the same for all records; questions of one record follow each other
 * @param text in the language of the request
 * @param choices empty unless the form is CHOICE
 * @param proposal what to show at first, in the form of an answer; absent: the user must enter something
 * @param required without an answer the run refuses its stage; else the proposal counts
 * @param answeredBefore the proposal is the answer given to an earlier import; it counts unless another one is sent
 * @param minimum smallest whole number, with {@code maximum}
 * @param maxLength longest text
 */
public record ImportQuestionResponse(String key, String code, ImportEntity entity, String externalId,
        String recordName, String text, ImportAnswerForm form, List<ImportChoiceResponse> choices,
        @Nullable String proposal, boolean required, boolean answeredBefore, @Nullable Integer minimum,
        @Nullable Integer maximum, @Nullable Integer maxLength) {
}
