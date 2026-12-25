package de.tiktak.grocman.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** Numbers in messages have the decimal separator of the message's language (Q-I18N-3). */
class MessageNumbersTest {

    private static Object german(Object argument) {
        return MessageNumbers.localize(argument, Locale.GERMAN);
    }

    @Test // Q-I18N-3: no grouping, the decimal places stay, never an exponent
    void decimals_haveTheSeparatorOfTheLanguage() {
        assertThat(german(new BigDecimal("210.75"))).isEqualTo("210,75");
        assertThat(german(new BigDecimal("280.00"))).isEqualTo("280,00");
        assertThat(german(new BigDecimal("-1234567.5"))).isEqualTo("-1234567,5");
        assertThat(german(new BigDecimal("2.1E+2"))).isEqualTo("210");
        assertThat(MessageNumbers.localize(new BigDecimal("210.75"), Locale.ENGLISH)).isEqualTo("210.75");
        assertThat(MessageNumbers.localize(new BigDecimal("210.75"), Locale.forLanguageTag("de-CH")))
                .isEqualTo("210.75");
    }

    @Test // Q-I18N-3: whole numbers and texts, such as codes with a point, are not touched
    void everythingElse_staysAsItIs() {
        assertThat(german(12_345)).isEqualTo(12_345);
        assertThat(german(9_007_199_254_740_991L)).isEqualTo(9_007_199_254_740_991L);
        assertThat(german("general.timeZone")).isEqualTo("general.timeZone");
        assertThat(german("1.5")).isEqualTo("1.5");
        assertThat(german(null)).isNull();
    }
}
