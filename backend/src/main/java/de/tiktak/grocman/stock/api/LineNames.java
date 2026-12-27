package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.masterdata.domain.RecordKind;
import de.tiktak.grocman.masterdata.domain.RecordName;
import de.tiktak.grocman.masterdata.domain.RecordNames;
import de.tiktak.grocman.stock.domain.FieldPaths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Names instead of ids in the lines of a request (API-SCRIPT-2): each {@code …Name} stands beside the property it
 * replaces, and a line has at most one of the two.
 */
@Component
class LineNames {

    static final String PRODUCT_NAME = "productName";
    static final String UNIT_NAME = "unitName";
    static final String LOCATION_NAME = "locationName";
    static final String STORE_NAME = "storeName";
    static final String PRODUCT_ID = "productId";

    private final RecordNames names;

    LineNames(RecordNames names) {
        this.names = names;
    }

    /**
     * A line whose records may be named.
     *
     * @param path what stands before the names of its fields, e.g. {@code lines[2].}
     */
    record Given(String path, LineOfRecords records) {

        static Given at(int index, LineOfRecords records) {
            return new Given(FieldPaths.line(index), records);
        }
    }

    /** The records of a line by id. */
    record Ids(long productId, @Nullable String unit, @Nullable Long locationId, @Nullable Long storeId) {
    }

    /**
     * The records of the lines, with a fixed number of queries; none when every line gives ids.
     *
     * @param lines that satisfy {@link RecordsGivenOnce}
     * @return one per line, in their order
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code NAME_NOT_RESOLVED}
     */
    List<Ids> resolve(List<Given> lines) {
        List<RecordName> named = new ArrayList<>();
        for (Given line : lines) {
            add(named, RecordKind.PRODUCT, line.path() + PRODUCT_NAME, line.records().productName());
            add(named, RecordKind.UNIT, line.path() + UNIT_NAME, line.records().unitName());
            add(named, RecordKind.LOCATION, line.path() + LOCATION_NAME, line.records().locationName());
            add(named, RecordKind.STORE, line.path() + STORE_NAME, line.records().storeName());
        }
        Map<String, Long> found = named.isEmpty() ? Map.of() : names.resolve(named);
        return lines.stream().map(line -> ids(line, found)).toList();
    }

    private static void add(List<RecordName> named, RecordKind kind, String field, @Nullable String name) {
        if (name != null) {
            named.add(new RecordName(kind, field, name));
        }
    }

    private static Ids ids(Given line, Map<String, Long> found) {
        Long unit = found.get(line.path() + UNIT_NAME);
        return new Ids(orGiven(found.get(line.path() + PRODUCT_NAME), line.records().productId()),
                unit == null ? line.records().unit() : unit.toString(),
                orGiven(found.get(line.path() + LOCATION_NAME), line.records().locationId()),
                orGiven(found.get(line.path() + STORE_NAME), line.records().storeId()));
    }

    private static @Nullable Long orGiven(@Nullable Long named, @Nullable Long given) {
        return named == null ? given : named;
    }
}
