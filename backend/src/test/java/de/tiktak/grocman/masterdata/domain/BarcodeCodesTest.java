package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** FM-P-4: which codes are accepted and which two are the same. */
class BarcodeCodesTest {

    private static final String FIELD = "barcode";

    private static void assertRefused(String code, String expected) {
        assertThat(BarcodeCodes.violation(FIELD, code)).get().extracting(FieldViolation::code).isEqualTo(expected);
        assertThat(BarcodeCodes.isValid(code)).isFalse();
    }

    @ParameterizedTest // FM-P-4: any symbology, no check digit, codes of a shop too
    @ValueSource(strings = {"4311501043271", "4311501043272", "96385074", "7", "INT-0815", "(01)04311501043271",
        "a.b_c+d*e$f?g#h", " 4 311501 043271 ", "\t4311501043271\r\n", "{x}"})
    void validCodes(String code) {
        assertThat(BarcodeCodes.violation(FIELD, code)).isEmpty();
        assertThat(BarcodeCodes.isValid(code)).isTrue();
    }

    @Test // FM-P-4
    void lengthIsLimited() {
        assertThat(BarcodeCodes.isValid("1".repeat(BarcodeCodes.MAX_LENGTH))).isTrue();
        assertThat(BarcodeCodes.isValid(" ".repeat(100) + "1".repeat(BarcodeCodes.MAX_LENGTH))).isTrue();
        assertRefused("1".repeat(BarcodeCodes.MAX_LENGTH + 1), ErrorCodes.FIELD_BARCODE_INVALID);
    }

    @ParameterizedTest // FM-P-4: what cannot be part of a path, control characters, accents, signs only
    @ValueSource(strings = {"12/34", "12\\34", "12;34", "12%34", "12\u000034", "\u001d0104311501043271", "K\u00e4se",
        "\uff11\uff12", "12\u200b34", "--", ".", ".."})
    void invalidCodes(String code) {
        assertRefused(code, ErrorCodes.FIELD_BARCODE_INVALID);
    }

    @Test // FM-P-4
    void blankCode_isRequired() {
        assertRefused("", ErrorCodes.FIELD_REQUIRED);
        assertRefused(" \t\u00a0", ErrorCodes.FIELD_REQUIRED);
    }

    @ParameterizedTest // FM-QR-1, FM-QR-7: printed labels name a product themselves
    @ValueSource(strings = {"grocman:p:12", "GROCMAN:P:12", "grcy:p:12:abc", "Grcy:p:12"})
    void ownLabels_areNoBarcodes(String code) {
        assertRefused(code, ErrorCodes.FIELD_BARCODE_IS_LABEL);
    }

    @ParameterizedTest // FM-P-4: the same code
    @CsvSource({"036000291452, 0036000291452", "036000291452, 00036000291452", "0 36000 29145 2, 036000291452",
        "int-0815, INT-0815"})
    void sameCode(String one, String other) {
        assertThat(BarcodeCodes.key(one)).isEqualTo(BarcodeCodes.key(other));
    }

    @ParameterizedTest // FM-P-4: leading zeros matter below 12 digits (EAN-8, shop codes) and in codes with letters
    @CsvSource({"0123, 123", "096385074, 96385074", "00000096385074, 96385074", "A01, A1", "12-34, 1234"})
    void differentCodes(String one, String other) {
        assertThat(BarcodeCodes.key(one)).isNotEqualTo(BarcodeCodes.key(other));
    }

    @Test // FM-P-4: shown as entered, only without white space
    void storedCode_keepsCaseAndZeros() {
        assertThat(BarcodeCodes.stored(" 0 36000 29145 2 ")).isEqualTo("036000291452");
        assertThat(BarcodeCodes.stored("Int 08")).isEqualTo("Int08");
        assertThat(BarcodeCodes.key("0".repeat(BarcodeCodes.MAX_LENGTH))).hasSize(BarcodeCodes.MAX_LENGTH);
    }

    @Test // FM-QR-2, FM-QR-7: labels of GrocMan and Grocy are told from barcodes, whatever they name
    void ownLabels_areRecognised() {
        assertThat(BarcodeCodes.isOwnLabel(" GrocMan:P:12\n")).isTrue();
        assertThat(BarcodeCodes.isOwnLabel("grcy:p:7")).isTrue();
        assertThat(BarcodeCodes.isOwnLabel("4311501043271")).isFalse();
        assertThat(BarcodeCodes.isOwnLabel("")).isFalse();
    }
}
