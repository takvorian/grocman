package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** FM-PR-1, FM-PR-3: a draft that cannot be stored is not built. */
class PriceDraftTest {

    private static final String DAY = "2024-05-10";

    private static PriceDraft draft(String date, String price, String amount, String note) {
        return new PriceDraft(LocalDate.parse(date), null, new BigDecimal(price), new BigDecimal(amount), 1, null,
                false, note);
    }

    @ParameterizedTest // FM-PR-1: the ends of every range, and trailing zeros
    @CsvSource({"1900-01-01, 0, 0.0001", "9999-12-31, 99999999.9999, 99999999999.9999", "2024-05-10, 1.290000, 1E+3"})
    void storableValues_areAccepted(String date, String price, String amount) {
        assertThatCode(() -> draft(date, price, amount, "n".repeat(500))).doesNotThrowAnyException();
    }

    @ParameterizedTest // FM-PR-1: the first value beyond each of them
    @CsvSource({"1899-12-31, 1, 1, date", "+10000-01-01, 1, 1, date", "2024-05-10, -0.0001, 1, packPrice",
        "2024-05-10, 1.23456, 1, packPrice", "2024-05-10, 100000000, 1, packPrice", "2024-05-10, 1, 0, packAmount",
        "2024-05-10, 1, -1, packAmount", "2024-05-10, 1, 0.00001, packAmount",
        "2024-05-10, 1, 100000000000, packAmount"})
    void otherValues_areRefusedByName(String date, String price, String amount, String component) {
        assertThatThrownBy(() -> draft(date, price, amount, null)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageEndingWith(" " + component);
    }

    @ParameterizedTest // FM-PR-1
    @ValueSource(strings = {"a\u0000b", "a\uD800"})
    void unstorableNote_isRefused(String note) {
        assertThatThrownBy(() -> draft(DAY, "1", "1", note)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageEndingWith(" note");
    }

    @Test // FM-PR-1
    void longNote_isRefused() {
        assertThatThrownBy(() -> draft(DAY, "1", "1", "n".repeat(501)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageEndingWith(" note");
    }
}
