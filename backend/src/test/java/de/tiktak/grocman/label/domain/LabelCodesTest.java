package de.tiktak.grocman.label.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The texts of the QR codes (FM-QR-1, FM-QR-7). */
class LabelCodesTest {

    @Test // FM-QR-1
    void ownCode_namesTheProduct() {
        assertThat(LabelCodes.ofProduct(42)).isEqualTo("grocman:p:42");
        assertThat(LabelCodes.parse("grocman:p:42")).contains(new LabelCodes.ProductCode(false, 42));
    }

    @Test // FM-QR-2: read like a barcode: case and white space do not matter
    void codes_areReadLikeBarcodes() {
        assertThat(LabelCodes.parse(" GROCMAN:P:42\r\n")).contains(new LabelCodes.ProductCode(false, 42));
    }

    @Test // FM-QR-7
    void grocyCode_namesGrocysProduct() {
        assertThat(LabelCodes.parse("grcy:p:7")).contains(new LabelCodes.ProductCode(true, 7));
    }

    @ParameterizedTest // FM-QR-7: the label of a stock entry names its product too; the entry is ignored
    @ValueSource(strings = {"grcy:p:7:abc", "GRCY:P:7:x5f3a1b2c4d5e6", "grcy:p:7:", "grcy:p:7:a:b", " grcy:p:7:a b "})
    void grocyCodeOfAnEntry_namesTheProduct(String code) {
        assertThat(LabelCodes.parse(code)).contains(new LabelCodes.ProductCode(true, 7));
    }

    @Test // FM-QR-7: within the limits of every scanned text
    void grocyCodeOfAnEntry_isHarmless() {
        String longest = "grcy:p:7:" + "x".repeat(55);
        assertThat(LabelCodes.parse(longest)).isPresent();
        assertThat(LabelCodes.parse(longest + "x")).isEmpty();
        for (String refused : new String[] {"/", "\\", ";", "%", "\u0000", "\u00e4"}) {
            assertThat(LabelCodes.parse("grcy:p:7:a" + refused)).as(refused).isEmpty();
        }
    }

    @ParameterizedTest // FM-QR-8 is not built: labels of other records, and texts that are no complete code
    @ValueSource(strings = {"grocman:s:1", "grocman:l:1", "grocman:p:7:abc", "grcy:s:1:abc", "grcy:p::abc", "grocman:p:",
        "grocman:p:-1", "grocman:p:x", "grocman:p:99999999999999999999", "4001234567890", ""})
    void otherCodes_nameNoProduct(String code) {
        assertThat(LabelCodes.parse(code)).isEmpty();
    }
}
