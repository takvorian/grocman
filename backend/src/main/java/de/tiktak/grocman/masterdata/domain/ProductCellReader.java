package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.text.CsvFormat;
import de.tiktak.grocman.common.text.UniqueNames;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Turns the cells of the CSV file into values (W06.5) and checks each by itself with the limits of the API
 * ({@link ProductFieldLimits}). Violations name the field as the API does.
 */
final class ProductCellReader {

    private static final Pattern RECORD_ID = Pattern.compile("\\d{1,18}");
    private static final Pattern WHOLE_NUMBER = Pattern.compile("-?\\d{1,9}");
    /** More digits than any amount has are refused before they are read. */
    private static final int MAX_NUMBER_LENGTH = 40;
    /** Longest text that names a record: no name of one is longer, nor {@code <key type>: <key>}. */
    private static final int RECORD_NAME_MAX_LENGTH = 255;
    /** Longest cell of tags, which has no limit of its own: more fits into no cell of a spreadsheet. */
    private static final int TAGS_MAX_LENGTH = 32_767;
    /** What spreadsheets make of a truth value when they save a file, in English and German. */
    private static final Map<String, Boolean> TRUTH_VALUES = Map.of("true", true, "false", false, "1", true, "0",
            false, "wahr", true, "falsch", false);

    /** The value of a cell, or why it has none. */
    private sealed interface Outcome {

        /** @param value {@code null} for an empty cell */
        record Value(@Nullable Object value) implements Outcome {
        }

        record Refused(String code, Object... args) implements Outcome {
        }
    }

    private final ProductNames names;
    private final ProductFieldLimits limits;
    private final CsvFormat.Dialect dialect;
    private final Pattern decimal;

    ProductCellReader(ProductNames names, ProductFieldLimits limits, CsvFormat.Dialect dialect) {
        this.names = names;
        this.limits = limits;
        this.dialect = dialect;
        this.decimal = Pattern.compile("-?\\d+(?:" + Pattern.quote(String.valueOf(dialect.decimalMark()))
                + "\\d+)?");
    }

    /**
     * The value of a cell.
     *
     * @return the value, {@code null} within it for an empty cell; empty when the cell is wrong, which was then added
     *     to {@code violations}
     */
    Optional<CellValue> read(ProductColumn column, String cell, List<FieldViolation> violations) {
        return switch (parse(column, cell)) {
            case Outcome.Refused refused -> {
                violations.add(new FieldViolation(column.field(), refused.code(), refused.args()));
                yield Optional.empty();
            }
            case Outcome.Value parsed -> {
                List<FieldViolation> found = column == ProductColumn.ID ? List.of()
                        : limits.violations(column.field(), parsed.value());
                violations.addAll(found);
                yield found.isEmpty() ? Optional.of(new CellValue(parsed.value())) : Optional.empty();
            }
        };
    }

    /** A value that was read; {@code null} for none. */
    record CellValue(@Nullable Object value) {
    }

    private Outcome parse(ProductColumn column, String cell) {
        String text = UniqueNames.displayName(cell);
        if (text.isEmpty()) {
            return new Outcome.Value(switch (column.type()) {
                case NAME -> "";
                case TAGS -> List.of();
                default -> null;
            });
        }
        return switch (column.type()) {
            case NAME -> text.length() <= NamedRecord.NAME_MAX_LENGTH ? new Outcome.Value(text)
                    : new Outcome.Refused(ErrorCodes.FIELD_NAME_TOO_LONG);
            case TEXT -> text.length() <= Product.DESCRIPTION_MAX_LENGTH ? new Outcome.Value(text)
                    : tooLong(Product.DESCRIPTION_MAX_LENGTH);
            case LINE -> line(column, text);
            case BOOLEAN -> allowed(TRUTH_VALUES.get(text.toLowerCase(Locale.ROOT)));
            case PRODUCT_KIND -> choice(ProductKind.values(), text);
            case DUE_TYPE -> choice(DueType.values(), text);
            case CHILL_MODE -> choice(ChillMode.values(), text);
            case ID -> RECORD_ID.matcher(text).matches() ? new Outcome.Value(Long.valueOf(text))
                    : new Outcome.Refused(ErrorCodes.FIELD_INVALID);
            case INTEGER -> WHOLE_NUMBER.matcher(text).matches() ? new Outcome.Value(Integer.valueOf(text))
                    : new Outcome.Refused(ErrorCodes.FIELD_INVALID);
            case DECIMAL -> decimal(text);
            case TAGS -> tags(text);
            case UNIT, PRODUCT, PRODUCT_GROUP, CONTAINER_TYPE, LOCATION, STORE -> record(column.type(), text);
        };
    }

    /** Refused before a comparison key is made of the text, which takes long for a long one. */
    private static Outcome tooLong(int maxLength) {
        return new Outcome.Refused(ErrorCodes.FIELD_TEXT_TOO_LONG, maxLength);
    }

    private static Outcome line(ProductColumn column, String text) {
        return SingleLineText.violation(column.field(), text, Product.LABEL_TEXT_MAX_LENGTH)
                .<Outcome>map(violation -> new Outcome.Refused(violation.code(), violation.args()))
                .orElseGet(() -> new Outcome.Value(SingleLineText.stored(text)));
    }

    private Outcome decimal(String text) {
        return text.length() <= MAX_NUMBER_LENGTH && decimal.matcher(text).matches()
                ? new Outcome.Value(new BigDecimal(text.replace(dialect.decimalMark(), '.')))
                : new Outcome.Refused(ErrorCodes.FIELD_CSV_NUMBER_FORMAT, String.valueOf(dialect.decimalMark()));
    }

    private static Outcome allowed(@Nullable Object value) {
        return value == null ? new Outcome.Refused(ErrorCodes.FIELD_VALUE_NOT_ALLOWED) : new Outcome.Value(value);
    }

    private static Outcome choice(Enum<?>[] values, String text) {
        return allowed(Arrays.stream(values).filter(value -> value.name().equalsIgnoreCase(text)).findFirst()
                .orElse(null));
    }

    private Outcome record(ProductColumn.CellType type, String name) {
        if (name.length() > RECORD_NAME_MAX_LENGTH) {
            return tooLong(RECORD_NAME_MAX_LENGTH);
        }
        Set<Long> found = names.of(type).find(name);
        return switch (found.size()) {
            case 0 -> new Outcome.Refused(ErrorCodes.FIELD_NAME_UNKNOWN);
            case 1 -> new Outcome.Value(found.iterator().next());
            default -> new Outcome.Refused(ErrorCodes.FIELD_NAME_AMBIGUOUS);
        };
    }

    /** By ascending id, as a stored product has them, so that another order is no change. */
    private Outcome tags(String text) {
        if (text.length() > TAGS_MAX_LENGTH) {
            return tooLong(TAGS_MAX_LENGTH);
        }
        List<Long> ids = new ArrayList<>();
        for (String name : ProductNames.splitTags(text)) {
            Outcome tag = record(ProductColumn.CellType.TAGS, name);
            if (!(tag instanceof Outcome.Value(Long id))) {
                return tag;
            }
            ids.add(id);
        }
        return new Outcome.Value(ids.stream().sorted().toList());
    }
}
