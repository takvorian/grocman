package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.domain.RecordKind;
import de.tiktak.grocman.masterdata.domain.RecordName;
import de.tiktak.grocman.masterdata.domain.RecordNames;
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
    private static final String NOT_NULL = ErrorCodes.constraintCode("NotNull");

    private final RecordNames names;

    LineNames(RecordNames names) {
        this.names = names;
    }

    /**
     * What a line gives of the four records.
     *
     * @param path what stands before the names of its fields, e.g. {@code lines[2].}
     * @param unit id or abbreviation (API-C-9)
     */
    record Given(String path, @Nullable Long productId, @Nullable String productName, @Nullable String unit,
            @Nullable String unitName, @Nullable Long locationId, @Nullable String locationName,
            @Nullable Long storeId, @Nullable String storeName) {
    }

    /** The records of a line by id. */
    record Ids(long productId, @Nullable String unit, @Nullable Long locationId, @Nullable Long storeId) {
    }

    /** What {@link #resolve} would not understand: no product, a blank name, a name beside what it replaces. */
    static List<FieldViolation> violationsOf(Given line) {
        List<FieldViolation> violations = new ArrayList<>();
        if (line.productId() == null && line.productName() == null) {
            violations.add(new FieldViolation(line.path() + PRODUCT_ID, NOT_NULL));
        }
        check(line.path() + PRODUCT_NAME, line.productName(), line.productId(), violations);
        check(line.path() + UNIT_NAME, line.unitName(), line.unit(), violations);
        check(line.path() + LOCATION_NAME, line.locationName(), line.locationId(), violations);
        check(line.path() + STORE_NAME, line.storeName(), line.storeId(), violations);
        return violations;
    }

    private static void check(String field, @Nullable String name, @Nullable Object replaced,
            List<FieldViolation> violations) {
        if (name != null && replaced != null) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_NOT_APPLICABLE));
        } else if (name != null && UniqueNames.displayName(name).isEmpty()) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_REQUIRED));
        }
    }

    /**
     * The records of the lines, with a fixed number of queries; none when every line gives ids.
     *
     * @param lines without {@link #violationsOf violations}
     * @return one per line, in their order
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code NAME_NOT_RESOLVED}
     */
    List<Ids> resolve(List<Given> lines) {
        List<RecordName> named = new ArrayList<>();
        for (Given line : lines) {
            add(named, RecordKind.PRODUCT, line.path() + PRODUCT_NAME, line.productName());
            add(named, RecordKind.UNIT, line.path() + UNIT_NAME, line.unitName());
            add(named, RecordKind.LOCATION, line.path() + LOCATION_NAME, line.locationName());
            add(named, RecordKind.STORE, line.path() + STORE_NAME, line.storeName());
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
        return new Ids(orGiven(found.get(line.path() + PRODUCT_NAME), line.productId()),
                unit == null ? line.unit() : unit.toString(),
                orGiven(found.get(line.path() + LOCATION_NAME), line.locationId()),
                orGiven(found.get(line.path() + STORE_NAME), line.storeId()));
    }

    private static @Nullable Long orGiven(@Nullable Long named, @Nullable Long given) {
        return named == null ? given : named;
    }
}
