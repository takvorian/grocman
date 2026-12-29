package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.common.text.MessageNumbers;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.security.domain.UserContact;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Puts mails into the language of their recipient (FM-N-4, Q-I18N-3); the texts come from {@code ui_text}. */
@Component
class MailTexts {

    private static final String LINE_BREAK = "\r\n";
    /** A line break in a subject would begin another header. */
    private static final Pattern CONTROL_CHARACTERS = Pattern.compile("[\\p{Cc}\\p{Zl}\\p{Zp}]+");

    private final MessageResolver messages;

    MailTexts(MessageResolver messages) {
        this.messages = messages;
    }

    /** The language the user chose while texts exist in it, else the default language of the installation. */
    Locale language(UserContact user) {
        return messages.supportedLocales().stream()
                .filter(locale -> locale.toLanguageTag().equals(user.language())).findFirst()
                .orElseGet(messages::defaultLocale);
    }

    /** One line, whatever the arguments hold. */
    String subject(MailContent content, Locale language) {
        return CONTROL_CHARACTERS.matcher(resolve(content.subject(), language)).replaceAll(" ").strip();
    }

    String body(MailContent content, Locale language) {
        return paragraphs(content, language).stream().map(lines -> String.join(LINE_BREAK, lines))
                .collect(Collectors.joining(LINE_BREAK + LINE_BREAK, "", LINE_BREAK));
    }

    /** The lines of every paragraph of the body. */
    List<List<String>> paragraphs(MailContent content, Locale language) {
        return content.paragraphs().stream()
                .map(lines -> lines.stream().map(line -> resolve(line, language)).toList()).toList();
    }

    private String resolve(MailText text, Locale language) {
        return messages.resolve(text.key(), language,
                text.args().stream().map(argument -> localized(argument, language)).toArray());
    }

    private Object localized(Object argument, Locale language) {
        return switch (argument) {
            case MailText text -> resolve(text, language);
            case LocalDate date -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(language)
                    .format(date);
            default -> MessageNumbers.localize(argument, language);
        };
    }
}
