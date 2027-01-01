package de.tiktak.grocman.importing.api;

import de.tiktak.grocman.common.validation.StorableText;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * The answer to a question of the preview.
 *
 * @param key of the question
 * @param answer the {@code choice} of one of its choices, a text or a whole number, by its {@code form}
 */
public record ImportAnswerRequest(@NotNull @Size(max = ImportAnswerRequest.KEY_MAX_LENGTH) @StorableText String key,
        @NotNull @Size(max = ImportAnswerRequest.ANSWER_MAX_LENGTH) @StorableText String answer) {

    static final int KEY_MAX_LENGTH = 400;
    static final int ANSWER_MAX_LENGTH = 1000;
}
