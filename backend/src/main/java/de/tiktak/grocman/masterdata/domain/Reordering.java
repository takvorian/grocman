package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Checks of a new order sent as the complete list of records (drag to reorder: locations, stores, product groups).
 * Position i of the list becomes sort order i + 1.
 */
final class Reordering {

    private Reordering() {
    }

    /**
     * The list must name every current record exactly once.
     *
     * @param field the list's field in the request
     * @throws ValidationException 400 with every violation: {@code DUPLICATE} on {@code field} for a record named
     *     twice, {@code UNKNOWN_ID} on {@code field[i].id} for an id that is not a current record (deleted meanwhile),
     *     {@code ORDER_INCOMPLETE} on {@code field} when current records are missing (created meanwhile)
     */
    static void requireEveryOnce(String field, List<RecordVersion> order, Set<Long> current) {
        List<FieldViolation> violations = new ArrayList<>();
        Set<Long> named = new HashSet<>();
        for (int index = 0; index < order.size(); index++) {
            long id = order.get(index).id();
            if (!named.add(id)) {
                violations.add(new FieldViolation(field, ErrorCodes.FIELD_DUPLICATE));
            } else if (!current.contains(id)) {
                violations.add(new FieldViolation(field + "[" + index + "].id", ErrorCodes.FIELD_UNKNOWN_ID));
            }
        }
        if (!named.containsAll(current)) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_ORDER_INCOMPLETE));
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations.stream().distinct().toList());
        }
    }

    /**
     * Sets the positions of {@code records} to the order of the list, after checking it and every version read.
     *
     * @return the records in the new order
     * @throws ValidationException 400 as {@link #requireEveryOnce}
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when a record changed since it was read
     */
    static <T extends OrderedRecord> List<T> apply(String field, List<RecordVersion> order, Map<Long, T> records) {
        requireEveryOnce(field, order, records.keySet());
        List<T> ordered = new ArrayList<>();
        for (int index = 0; index < order.size(); index++) {
            T record = records.get(order.get(index).id());
            verify(order.get(index).version(), record);
            record.setSortOrder(index + 1);
            ordered.add(record);
        }
        return ordered;
    }

    /** @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} unless {@code version} is the entity's */
    static void verify(@Nullable Long version, BaseEntity entity) {
        if (version == null) {
            throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        }
        OptimisticLocking.verify(version, entity);
    }
}
