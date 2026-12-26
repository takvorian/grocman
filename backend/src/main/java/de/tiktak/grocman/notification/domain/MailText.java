package de.tiktak.grocman.notification.domain;

import java.util.List;

/**
 * A text of a mail (FM-N-4): a text key with its arguments, put into words only in the language of the recipient.
 *
 * @param args never formatted beforehand: a {@code BigDecimal} gets the decimal separator and a {@code LocalDate} the
 *     date format of the language, a {@code MailText} (the label of an enum) is resolved itself; anything else is
 *     written as it is
 */
public record MailText(String key, List<Object> args) {

    public MailText {
        args = List.copyOf(args);
    }

    public static MailText of(String key, Object... args) {
        return new MailText(key, List.of(args));
    }
}
