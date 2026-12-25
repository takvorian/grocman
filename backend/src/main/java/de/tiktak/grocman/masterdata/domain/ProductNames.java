package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * The names of the records products refer to, and with them the cells of the CSV file as canonical text (W06.5):
 * decimals with a point and without trailing zeros, {@code true} and {@code false}, enum values and records by name,
 * tags separated by {@value #TAG_SEPARATOR}.
 *
 * @param records per type of a reference its directory; {@code TAGS} holds the keys for products
 */
record ProductNames(Map<ProductColumn.CellType, NameDirectory> records) {

    static final char TAG_SEPARATOR = '|';
    private static final char ESCAPE = '\\';

    NameDirectory of(ProductColumn.CellType type) {
        return records.get(type);
    }

    /** The same with other names of the products. */
    ProductNames withProducts(NameDirectory products) {
        Map<ProductColumn.CellType, NameDirectory> changed = new EnumMap<>(records);
        changed.put(ProductColumn.CellType.PRODUCT, products);
        return new ProductNames(changed);
    }

    /** The text of a value; {@code null} when there is none. */
    @Nullable String text(ProductColumn column, @Nullable Object value) {
        return switch (value) {
            case null -> null;
            case BigDecimal amount -> plain(amount);
            case Collection<?> tags -> tags.isEmpty() ? null : tags.stream()
                    .map(tag -> escape(of(column.type()).nameOf((Long) tag)))
                    .collect(Collectors.joining(String.valueOf(TAG_SEPARATOR)));
            case Long id when records.containsKey(column.type()) -> of(column.type()).nameOf(id);
            default -> value.toString();
        };
    }

    private static String plain(BigDecimal amount) {
        return amount.signum() == 0 ? "0" : amount.stripTrailingZeros().toPlainString();
    }

    private static String escape(String name) {
        StringBuilder escaped = new StringBuilder();
        for (char c : name.toCharArray()) {
            if (c == TAG_SEPARATOR || c == ESCAPE) {
                escaped.append(ESCAPE);
            }
            escaped.append(c);
        }
        return escaped.toString();
    }

    /** The names in a cell of tags; empty ones are left out. */
    static List<String> splitTags(String cell) {
        List<String> names = new ArrayList<>();
        StringBuilder name = new StringBuilder();
        for (int index = 0; index < cell.length(); index++) {
            char c = cell.charAt(index);
            if (c == ESCAPE && index + 1 < cell.length()) {
                index++;
                name.append(cell.charAt(index));
            } else if (c == TAG_SEPARATOR) {
                names.add(name.toString());
                name.setLength(0);
            } else {
                name.append(c);
            }
        }
        names.add(name.toString());
        return names.stream().filter(tag -> !UniqueNames.isBlank(tag)).toList();
    }
}
