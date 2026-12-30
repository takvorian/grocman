package de.tiktak.grocman.importing.domain;

import java.math.BigDecimal;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * A row of a table of Grocy: numbers are JSON numbers with up to 17 digits, flags 0 or 1, nothing is {@code null}, and
 * texts can have white space at their ends.
 */
record GrocyRow(long id, JsonNode properties) {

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
        return value.isValueNode() && !value.isNull() ? value.asString() : null;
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
