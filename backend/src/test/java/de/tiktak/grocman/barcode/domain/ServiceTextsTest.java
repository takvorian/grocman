package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** FM-BC-2: what anybody can write into an open database is cleaned before it is used. */
class ServiceTextsTest {

    @Test
    void aText_becomesOneLineOfAllowedCharacters() {
        assertThat(ServiceTexts.line("  Bio\u0000-\u202EMilch \n\t 3,5\u00a0% ", 50)).contains("Bio-Milch 3,5 %");
    }

    @Test
    void aLongText_isCutOffBetweenCharacters() {
        assertThat(ServiceTexts.line("ab\uD83C\uDF4E", 3)).contains("ab");
        assertThat(ServiceTexts.line("ab cd", 3)).contains("ab");
    }

    @Test
    void anEmptyText_isNone() {
        assertThat(ServiceTexts.line(null, 5)).isEmpty();
        assertThat(ServiceTexts.line(" \u0000 ", 5)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"3.5, 3.5", "'3,5 g', 3.5", "' 268', 268", "1.23456, 1.2346", "1e2, 100", "0, 0"})
    void aNumber_isRead(String text, BigDecimal number) {
        assertThat(ServiceTexts.number(text)).isEqualTo(number);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "-3", "many", "1.2.3", "1e99", "1e2000000000", "10001", "NaN",
            "0000000000000000000000000000001"})
    void anImplausibleNumber_isNone(String text) {
        assertThat(ServiceTexts.number(text)).isNull();
    }

    @Test
    void onlyCompleteWebAddresses_areTaken() {
        assertThat(ServiceTexts.webAddress(" https://example.org/a.jpg ")).contains("https://example.org/a.jpg");
        assertThat(ServiceTexts.webAddress(null)).isEmpty();
        assertThat(ServiceTexts.webAddress("https://example.org/" + "a".repeat(1000))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "javascript:alert(1)", "//example.org/a", "a.jpg", "https://user:pw@example.org/a",
            "https://example.org/a b", "file:///a", "https:///a"})
    void anythingElse_isNoAddress(String text) {
        assertThat(ServiceTexts.webAddress(text)).isEmpty();
    }
}
