package de.tiktak.grocman.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.text.PropertiesMessageResolver;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;

/** Texts of problem details. */
class ProblemResponseFactoryTest {

    private final ProblemResponseFactory problems = new ProblemResponseFactory(new PropertiesMessageResolver());

    @AfterEach
    void resetLanguage() {
        LocaleContextHolder.resetLocaleContext();
    }

    private String detail(Locale language) {
        LocaleContextHolder.setLocale(language);
        return problems.problem(HttpStatus.UNPROCESSABLE_CONTENT, "TEST_RULE",
                List.of(new BigDecimal("1210.75"), 1500), "/test").getBody().detail();
    }

    @Test // Q-I18N-3: a decimal number in detail has the separator of the message's language, whole numbers stay
    void detail_writesNumbersInItsLanguage() {
        assertThat(detail(Locale.GERMAN)).isEqualTo("Regel 1210,75 verbietet das für 1500.");
        assertThat(detail(Locale.ENGLISH)).isEqualTo("Rule 1210.75 forbids this for 1500.");
    }
}
