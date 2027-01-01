package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * What a barcode may look like and when two of them are the same (FM-P-4).
 *
 * <p><b>Accepted</b> are 1 to {@value #MAX_LENGTH} characters of printable ASCII with at least one letter or digit,
 * without {@code / \ ; %}, which no server accepts inside a path ({@code GET /barcodes/{code}}). Any symbology is
 * possible and no check digit is verified: shops use codes of their own (FM-BC-4). White space is removed wherever it
 * stands, so that a number typed in groups as printed is the scanned one. GrocMan's and Grocy's own labels
 * ({@code grocman:…}, {@code grcy:…}; FM-QR-1, FM-QR-7) name a product themselves and are no barcodes.
 *
 * <p><b>The same</b> are two codes with the same {@link #key}: case is ignored, and a number of 12 to 14 digits counts
 * as GTIN, filled with zeros to 14 digits, because scanners report one and the same UPC-A code with 12 digits or as
 * EAN-13 with a leading zero. In every other code leading zeros matter: {@code 0123} is not {@code 123}.
 */
public final class BarcodeCodes {

    /** Longest code (column {@code product_barcode.barcode}); a GS1-128 symbol holds at most 48 characters. */
    public static final int MAX_LENGTH = 64;

    private static final Pattern WHITE_SPACE = Pattern.compile("[\\p{Zs}\\t\\n\\x0B\\f\\r]+");
    private static final Pattern ALLOWED = Pattern.compile("(?=.*[0-9A-Za-z])[!-~&&[^/\\\\;%]]{1," + MAX_LENGTH + "}");
    private static final Pattern OWN_LABEL = Pattern.compile("(?:grocman|grcy):.*", Pattern.CASE_INSENSITIVE);
    private static final Pattern GTIN = Pattern.compile("[0-9]{12,14}");
    private static final int GTIN_LENGTH = 14;
    /** EAN-8, UPC-A, EAN-13/GTIN-13, GTIN-14 (FM-BC-4). */
    private static final Pattern WITH_CHECK_DIGIT = Pattern.compile("[0-9]{8}|[0-9]{12,14}");
    private static final int CHECK_DIGIT_MODULUS = 10;
    private static final int ODD_POSITION_WEIGHT = 3;

    private BarcodeCodes() {
    }

    /** The code as stored and shown: without white space. */
    public static String stored(String code) {
        return WHITE_SPACE.matcher(code).replaceAll("");
    }

    /** What is compared: equal for two codes that are the same, whatever the collation of the database. */
    public static String key(String code) {
        String stored = stored(code);
        return GTIN.matcher(stored).matches() ? "0".repeat(GTIN_LENGTH - stored.length()) + stored
                : stored.toUpperCase(Locale.ROOT);
    }

    /** A key that no code has, for it contains a character that is not accepted; another one with every call. */
    static String unclaimedKey() {
        return "%" + UUID.randomUUID();
    }

    /** Whether {@code code} is the text of a label GrocMan or Grocy prints ({@code grocman:…}, {@code grcy:…}). */
    public static boolean isOwnLabel(String code) {
        return OWN_LABEL.matcher(stored(code)).matches();
    }

    /**
     * Whether the code is an article number that means the same product everywhere (FM-BC-4): EAN-8, UPC-A,
     * EAN-13/GTIN-13 or GTIN-14 with the right check digit.
     */
    static boolean isArticleNumber(String code) {
        String stored = stored(code);
        return WITH_CHECK_DIGIT.matcher(stored).matches() && hasRightCheckDigit(stored);
    }

    /** From the right, the check digit first, the digits count 1, 3, 1, 3 …; the sum is a multiple of 10. */
    private static boolean hasRightCheckDigit(String digits) {
        int sum = 0;
        for (int fromRight = 0; fromRight < digits.length(); fromRight++) {
            int digit = digits.charAt(digits.length() - 1 - fromRight) - '0';
            sum += fromRight % 2 == 0 ? digit : digit * ODD_POSITION_WEIGHT;
        }
        return sum % CHECK_DIGIT_MODULUS == 0;
    }

    /** Whether {@code code} can be a stored barcode at all. */
    static boolean isValid(String code) {
        return violation("", code).isEmpty();
    }

    /** {@code REQUIRED}, {@code BARCODE_INVALID} or {@code BARCODE_IS_LABEL} on {@code field}. */
    public static Optional<FieldViolation> violation(String field, String code) {
        String stored = stored(code);
        if (stored.isEmpty()) {
            return Optional.of(new FieldViolation(field, ErrorCodes.FIELD_REQUIRED));
        }
        if (!ALLOWED.matcher(stored).matches()) {
            return Optional.of(new FieldViolation(field, ErrorCodes.FIELD_BARCODE_INVALID, MAX_LENGTH));
        }
        return isOwnLabel(stored)
                ? Optional.of(new FieldViolation(field, ErrorCodes.FIELD_BARCODE_IS_LABEL)) : Optional.empty();
    }
}
