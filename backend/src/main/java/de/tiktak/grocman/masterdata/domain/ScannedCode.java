package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ValidationException;

/**
 * A scanned or typed barcode for other modules, checked and compared by the rules of the barcodes of products
 * (FM-P-4, {@link BarcodeCodes}).
 *
 * @param text the code without white space, as it would be stored
 * @param key equal for two codes that are the same (a UPC-A code and its EAN-13 form)
 * @param articleNumber whether it is an EAN-8, UPC-A, EAN-13 or GTIN-14 with the right check digit: only such a code
 *     means the same product everywhere (FM-BC-4)
 */
public record ScannedCode(String text, String key, boolean articleNumber) {

    /**
     * @param field the request field the code came from
     * @throws ValidationException 400 on {@code field}: {@code REQUIRED}, {@code BARCODE_INVALID} or
     *     {@code BARCODE_IS_LABEL} for a text no barcode can be
     */
    public static ScannedCode of(String field, String code) {
        BarcodeCodes.violation(field, code).ifPresent(violation -> {
            throw new ValidationException(violation);
        });
        return new ScannedCode(BarcodeCodes.stored(code), BarcodeCodes.key(code), BarcodeCodes.isArticleNumber(code));
    }
}
