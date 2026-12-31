package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.domain.TimePrecision;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * A row of Grocy's table {@code stock} (FM-IMP-3).
 *
 * @param product number of its product, 0 when it names none
 * @param stockId what Grocy keeps when it divides or moves stock; several rows can have the same; {@code null} when it
 *     does not say which others are the same stock
 * @param amount can be below 0 after a defect of Grocy; {@code null}: missing, no number, or one of a senseless size
 * @param location number of its location, 0 when it names none
 */
record GrocyStockRow(long id, long product, @Nullable String stockId, @Nullable BigDecimal amount, long location,
        GrocyRow row) {

    static final int AMOUNT_SCALE = 4;
    static final String AMOUNT = "amount";
    static final String LOCATION = "location_id";
    static final String OPEN = "open";
    static final String PRICE = "price";
    static final String STORE = "shopping_location_id";
    static final String STOCK_ID = "stock_id";
    /** Grocy says so of what never expires (D35). */
    private static final LocalDate NEVER = LocalDate.of(2999, 12, 31);
    /** Grocy calculates with floating-point numbers: 0.30000000000000004 is 0.3 (FM-IMP-3). */
    private static final BigDecimal FLOATING_POINT_NOISE = new BigDecimal("0.000000001");

    static List<GrocyStockRow> read(List<GrocyRow> rows) {
        return rows.stream().map(GrocyStockRow::of).toList();
    }

    private static GrocyStockRow of(GrocyRow row) {
        String stockId = row.text(STOCK_ID);
        BigDecimal amount = row.number(AMOUNT);
        return new GrocyStockRow(row.id(), row.reference("product_id").orElse(0),
                stockId == null || stockId.isBlank() ? null : stockId,
                amount == null ? null : withoutNoise(amount), row.reference(LOCATION).orElse(0), row);
    }

    private static BigDecimal withoutNoise(BigDecimal amount) {
        BigDecimal rounded = amount.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
        return rounded.subtract(amount).abs().compareTo(FLOATING_POINT_NOISE) > 0 ? amount : rounded;
    }

    /** The products with stock that has a real due date (D35). */
    static Set<Long> productsWithDueDate(List<GrocyRow> rows) {
        return read(rows).stream().filter(row -> row.date(StockDate.DUE_DATE) != null).map(GrocyStockRow::product)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Whether Grocy says which other rows are the same stock, but not in a way that can be read. */
    boolean isStockIdUnreadable() {
        return row.isUnreadableText(STOCK_ID);
    }

    /** {@code null}: Grocy does not say it in a way that can be read. */
    @Nullable Boolean opened() {
        boolean opened = row.flag(OPEN, false);
        return opened == row.flag(OPEN, true) ? opened : null;
    }

    /** Whether Grocy says that there is nothing; a property that is missing says nothing at all. */
    boolean isNone(String column) {
        JsonNode value = row.properties().path(column);
        return value.isNull() || value.isString() && value.stringValue().isBlank();
    }

    /** Whether it names another record, or none. */
    boolean isReferenceReadable(String column) {
        return row.properties().has(column) && !row.isUnreadableReference(column);
    }

    /** Whether there is nothing to quote in a message. */
    boolean isAbsent(String column) {
        return !row.properties().has(column) || isNone(column);
    }

    /** As Grocy has it, for messages: something that is no single value has no text. */
    String sent(String column) {
        return isAbsent(column) ? "" : Objects.requireNonNullElse(row.text(column), "?").strip();
    }

    /** {@code null} for none, for the due date of what never expires and for one that is not {@link #isUsable}. */
    @Nullable LocalDate date(StockDate property) {
        LocalDate date = parsed(property);
        return date == null || !TimePrecision.isStorable(date) || isNever(property, date) ? null : date;
    }

    /** Whether GrocMan can take over what Grocy has there, nothing included. */
    boolean isUsable(StockDate property) {
        LocalDate date = parsed(property);
        return date == null ? isNone(property.column()) : TimePrecision.isStorable(date);
    }

    private @Nullable LocalDate parsed(StockDate property) {
        try {
            return LocalDate.parse(sent(property.column()));
        } catch (DateTimeParseException none) {
            return null;
        }
    }

    private static boolean isNever(StockDate property, LocalDate date) {
        return property == StockDate.DUE_DATE && date.equals(NEVER);
    }
}
