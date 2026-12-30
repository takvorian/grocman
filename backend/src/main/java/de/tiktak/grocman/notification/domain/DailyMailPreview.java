package de.tiktak.grocman.notification.domain;

import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * What the next daily mail to a user would be, as far as it is known now (W23.2, FM-N-2): neither its time nor that
 * there is at most one a day is considered.
 *
 * @param obstacle why no mail would be sent whatever there is to say; {@code null}: nothing is in its way
 * @param mail {@code null}: there is nothing to say to the user. Also there when only the sending would fail
 */
public record DailyMailPreview(@Nullable MailObstacle obstacle, @Nullable Written mail) {

    /**
     * The mail in the language of its recipient.
     *
     * @param paragraphs each a list of lines
     */
    public record Written(Locale language, String subject, List<List<String>> paragraphs) {
    }
}
