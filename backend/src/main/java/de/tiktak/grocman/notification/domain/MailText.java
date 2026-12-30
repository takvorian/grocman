package de.tiktak.grocman.notification.domain;

import java.time.LocalDate;
import java.time.temporal.TemporalAccessor;
import java.util.Date;
import java.util.List;

/**
 * A text of a mail (FM-N-4): a text key with its arguments, put into words only in the language of the recipient.
 *
 * @param args never formatted beforehand: a {@code BigDecimal} gets the decimal separator and a {@code LocalDate} the
 *     date format of the language, a {@code MailText} (the label of an enum) is resolved itself; anything else is
 *     written as it is. Every other date or time is refused: only the caller
 *     knows the time zone (Q-NF-5)
 */
public record MailText(String key, List<Object> args) {

    public MailText {
        args = List.copyOf(args);
        if (args.stream().anyMatch(MailText::isPointInTime)) {
            throw new IllegalArgumentException("Pass a LocalDate in the time zone of the installation to " + key);
        }
    }

    /** Every date or time but a {@code LocalDate}: it would be written in no language and perhaps for another day. */
    private static boolean isPointInTime(Object argument) {
        return argument instanceof TemporalAccessor && !(argument instanceof LocalDate) || argument instanceof Date;
    }

    public static MailText of(String key, Object... args) {
        return new MailText(key, List.of(args));
    }
}
