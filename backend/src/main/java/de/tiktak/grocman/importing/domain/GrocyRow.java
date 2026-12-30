package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.barcode.domain.SecretMask;
import java.math.BigDecimal;
import java.util.Map;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * A row of a table of Grocy: numbers are JSON numbers with up to 17 digits, flags 0 or 1, nothing is {@code null}, and
 * texts can have white space at their ends.
 *
 * @param mask hides the key of Grocy in every text of the row (Q-SEC-9)
 */
record GrocyRow(long id, JsonNode properties, SecretMask mask) {

    static final String ID = "id";
    /** Calculating with {@code 1e999999999} would need gigabytes. */
    private static final int MAX_MAGNITUDE = 100;

    /** The number of a row, empty when it has none. */
    static OptionalLong idOf(JsonNode row) {
        return positive(row.path(ID));
    }

    private static OptionalLong positive(JsonNode number) {
        return number.isIntegralNumber() && number.canConvertToLong() && number.longValue() > 0
                ? OptionalLong.of(number.longValue()) : OptionalLong.empty();
    }

    /** As sent; {@code null} for nothing. */
    @Nullable String text(String property) {
        JsonNode value = properties.path(property);
        return value.isValueNode() && !value.isNull() ? mask.hide(value.asString()) : null;
    }

    /** Whether any text of the row contains the key of Grocy: such a record is not imported. */
    boolean holdsKey() {
        return properties.properties().stream().map(Map.Entry::getValue).filter(JsonNode::isString)
                .anyMatch(value -> mask.holdsCredential(value.stringValue()));
    }

    /** The same for a text made from one of the row: a key written with character references, for example. */
    boolean holdsKey(String text) {
        return mask.holdsCredential(text);
    }

    boolean flag(String property, boolean ifAbsent) {
        JsonNode value = properties.path(property);
        return value.isNumber() ? value.decimalValue().signum() != 0
                : value.isBoolean() ? value.booleanValue() : ifAbsent;
    }

    /** {@code null} for no number, and for one of a size that means nothing in a household. */
    @Nullable BigDecimal number(String property) {
        JsonNode value = properties.path(property);
        if (!value.isNumber()) {
            return null;
        }
        BigDecimal number = value.decimalValue();
        return Math.abs((long) number.precision() - number.scale()) > MAX_MAGNITUDE ? null : number;
    }

    /** The number of another row; Grocy does not check that it exists. */
    OptionalLong reference(String property) {
        return positive(properties.path(property));
    }
}
