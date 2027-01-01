package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.text.MessageNumbers;
import de.tiktak.grocman.common.text.MessageResolver;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/** Messages and questions in the language of whoever reads them (Q-I18N-1). */
@Component
public class ImportTexts {

    private static final String MESSAGE = "server.import.message.";
    private static final String QUESTION = "server.import.question.";

    private final MessageResolver messages;

    ImportTexts(MessageResolver messages) {
        this.messages = messages;
    }

    public String message(ImportNotice notice, Locale language) {
        return resolve(MESSAGE + notice.code(), notice.arguments(), language);
    }

    public String question(ImportQuestion question, Locale language) {
        return resolve(QUESTION + question.code(), question.arguments(), language);
    }

    public String argument(ImportArgument argument, Locale language) {
        return switch (argument.kind()) {
            case TEXT -> argument.text();
            case NUMBER -> MessageNumbers.localize(new BigDecimal(argument.text()), language).toString();
            case DATE -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(language)
                    .format(LocalDate.parse(argument.text()));
            case KEY -> resolve(argument.text(), argument.arguments(), language);
        };
    }

    private String resolve(String key, List<ImportArgument> arguments, Locale language) {
        return messages.resolve(key, language,
                arguments.stream().<Object>map(argument -> argument(argument, language)).toArray());
    }
}
