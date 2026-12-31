package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.barcode.domain.SecretMask;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * A row of a table of Grocy: numbers are JSON numbers with up to 17 digits, flags 0 or 1, nothing is {@code null}, and
 * texts can have white space at their ends. A number written as a text ({@code "1.5"}) counts as that number; a text
 * that is none is {@link #isUnreadable unreadable}, which is something else than nothing.
 *
 * @param mask hides the key of Grocy in every text of the row (Q-SEC-9)
 */
record GrocyRow(long id, JsonNode properties, SecretMask mask) {

    static final String ID = "id";
    /** Calculating with {@code 1e999999999} would need gigabytes. */
    private static final int MAX_MAGNITUDE = 100;
    private static final BigDecimal MAX_ID = BigDecimal.valueOf(Long.MAX_VALUE);
    private static final Pattern NUMBER = Pattern.compile("[+-]?[0-9]{1,100}(\\.[0-9]{0,100})?([eE][+-]?[0-9]{1,3})?");

    /** The number of a row, empty when it has none. */
    static OptionalLong idOf(JsonNode row) {
        return positive(row.path(ID));
    }

    private static OptionalLong positive(JsonNode value) {
        BigDecimal number = decimal(value);
        return number != null && number.signum() > 0 && number.stripTrailingZeros().scale() <= 0
                && number.compareTo(MAX_ID) <= 0 ? OptionalLong.of(number.longValueExact()) : OptionalLong.empty();
    }

    /** {@code null} for no number, and for one of a size that means nothing in a household. */
    private static @Nullable BigDecimal decimal(JsonNode value) {
        BigDecimal number = value.isNumber() ? value.decimalValue()
                : value.isBoolean() ? value.booleanValue() ? BigDecimal.ONE : BigDecimal.ZERO
                : value.isString() && NUMBER.matcher(value.stringValue().strip()).matches()
                        ? new BigDecimal(value.stringValue().strip()) : null;
        return number == null || Math.abs((long) number.precision() - number.scale()) > MAX_MAGNITUDE ? null : number;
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
        BigDecimal number = number(property);
        return number == null ? ifAbsent : number.signum() != 0;
    }

    /** {@code null} for nothing, and for what is {@link #isUnreadable unreadable}. */
    @Nullable BigDecimal number(String property) {
        return decimal(properties.path(property));
    }

    /** Whether the row says something here that is no number, or none of a size a household has. */
    boolean isUnreadable(String property) {
        JsonNode value = properties.path(property);
        return !value.isMissingNode() && !value.isNull() && decimal(value) == null
                && !(value.isString() && value.stringValue().isBlank());
    }

    /** The same for the number of another row, which is no fraction and not below 0; 0 is none. */
    boolean isUnreadableReference(String property) {
        BigDecimal number = number(property);
        return number == null ? isUnreadable(property) : number.signum() != 0 && reference(property).isEmpty();
    }

    /** Whether the row says something here that is no text: a list, for example. */
    boolean isUnreadableText(String property) {
        JsonNode value = properties.path(property);
        return !value.isMissingNode() && !value.isValueNode();
    }

    /** What the row has there, for a message about something unreadable. */
    String asSent(String property) {
        return Objects.requireNonNullElse(text(property), "?");
    }

    /** The number of another row; Grocy does not check that it exists. */
    OptionalLong reference(String property) {
        return positive(properties.path(property));
    }
}
