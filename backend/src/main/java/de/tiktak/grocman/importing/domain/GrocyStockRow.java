package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.domain.TimePrecision;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * A row of Grocy's table {@code stock} (FM-IMP-3).
 *
 * @param product number of its product, 0 when it names none
 * @param stockId what Grocy keeps when it divides or moves stock; several rows can have the same
 * @param amount can be below 0 after a defect of Grocy
 * @param location number of its location, 0 when it names none
 */
record GrocyStockRow(long id, long product, String stockId, BigDecimal amount, long location, GrocyRow row) {

    static final int AMOUNT_SCALE = 4;
    /** Grocy says so of what never expires (D35). */
    private static final LocalDate NEVER = LocalDate.of(2999, 12, 31);
    /** Grocy calculates with floating-point numbers: 0.30000000000000004 is 0.3 (FM-IMP-3). */
    private static final BigDecimal FLOATING_POINT_NOISE = new BigDecimal("0.000000001");

    static List<GrocyStockRow> read(List<GrocyRow> rows) {
        return rows.stream().map(GrocyStockRow::of).toList();
    }

    private static GrocyStockRow of(GrocyRow row) {
        String stockId = row.text("stock_id");
        BigDecimal amount = row.number("amount");
        return new GrocyStockRow(row.id(), row.reference("product_id").orElse(0),
                stockId == null || stockId.isBlank() ? "#" + row.id() : stockId,
                amount == null ? BigDecimal.ZERO : withoutNoise(amount), row.reference("location_id").orElse(0), row);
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

    boolean isOpened() {
        return row.flag("open", false);
    }

    /** {@code null} for none, for the due date of what never expires and for one that is not {@link #isUsable}. */
    @Nullable LocalDate date(StockDate property) {
        LocalDate date = parsed(property);
        return date == null || !TimePrecision.isStorable(date) || isNever(property, date) ? null : date;
    }

    /** Whether GrocMan can take over what Grocy has there, nothing included. */
    boolean isUsable(StockDate property) {
        LocalDate date = parsed(property);
        return date == null ? sent(property).isEmpty() : TimePrecision.isStorable(date);
    }

    String sent(StockDate property) {
        String text = row.text(property.column());
        return text == null ? "" : text.strip();
    }

    private @Nullable LocalDate parsed(StockDate property) {
        try {
            return LocalDate.parse(sent(property));
        } catch (DateTimeParseException none) {
            return null;
        }
    }

    private static boolean isNever(StockDate property, LocalDate date) {
        return property == StockDate.DUE_DATE && date.equals(NEVER);
    }
}
