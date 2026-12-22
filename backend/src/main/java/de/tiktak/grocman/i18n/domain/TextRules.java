package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.text.TextPattern;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.common.validation.StorableTextValidator;
import jakarta.validation.constraints.NotBlank;
import java.util.Optional;
import java.util.Set;

/**
 * The checks of a text entered by the user, shared by W25.1 save and W25.4 import, in this order: not blank (like
 * {@code @NotBlank}, same code; also a text of nothing but invisible characters such as U+200B,
 * {@link TextPattern#isBlank}), storable, not too long, braces only in placeholders, the same placeholders as the
 * shipped English text (Q-I18N-5). The request of a save checks the first three with its annotations already (blank
 * there only for white space). The English default is the reference, also when the English text itself is edited:
 * the code passes exactly those arguments.
 */
final class TextRules {

    private static final String NOT_BLANK = ErrorCodes.constraintCode(NotBlank.class.getSimpleName());
    private static final String STORABLE_TEXT = ErrorCodes.constraintCode(StorableText.class.getSimpleName());

    private TextRules() {
    }

    /** The first rule {@code text} breaks, as field error of {@code field}. */
    static Optional<FieldViolation> violation(String field, String text, Set<Integer> englishPlaceholders) {
        if (TextPattern.isBlank(text)) {
            return Optional.of(new FieldViolation(field, NOT_BLANK));
        }
        if (!StorableTextValidator.isStorable(text)) {
            return Optional.of(new FieldViolation(field, STORABLE_TEXT));
        }
        if (text.length() > UiText.CONTENT_MAX_LENGTH) {
            return Optional.of(new FieldViolation(field, ErrorCodes.FIELD_TEXT_TOO_LONG, UiText.CONTENT_MAX_LENGTH));
        }
        if (!TextPattern.isValid(text)) {
            return Optional.of(new FieldViolation(field, ErrorCodes.FIELD_TEXT_PATTERN_INVALID));
        }
        if (!TextPattern.placeholders(text).equals(englishPlaceholders)) {
            return Optional.of(englishPlaceholders.isEmpty()
                    ? new FieldViolation(field, ErrorCodes.FIELD_PLACEHOLDERS_NOT_ALLOWED)
                    : new FieldViolation(field, ErrorCodes.FIELD_PLACEHOLDER_MISMATCH,
                            TextPattern.describe(englishPlaceholders)));
        }
        return Optional.empty();
    }

    /** The placeholders of the English text: of its shipped default, or of its content if nothing is shipped. */
    static Set<Integer> englishPlaceholders(UiText english) {
        return TextPattern.placeholders(english.hasDefault() ? english.getDefaultContent() : english.getContent());
    }
}
