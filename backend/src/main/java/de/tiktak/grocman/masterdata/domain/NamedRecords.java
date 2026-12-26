package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.persistence.NamedRecordRepository;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;

/** What the services of {@link NamedRecord}s share: name rules, lookup, saving with the name's unique constraint. */
final class NamedRecords {

    /** Field of the name, as named in the requests. */
    static final String NAME_FIELD = "name";

    /** Sorting by name sorts by the comparison key (same order on every database, D11). */
    private static final Map<String, String> SORT_ALIASES = Map.of(NAME_FIELD, "normalizedName");
    /** The foreign keys of {@code store_product_group_order} to its store and its product group. */
    private static final List<String> ORDER_ROW_FOREIGN_KEYS = List.of("fk_store_product_group_order_store",
            "fk_store_product_group_order_group");

    private NamedRecords() {
    }

    /** {@code pageable} as the list queries need it. */
    static Pageable sorted(Pageable pageable) {
        return SortAliases.replace(pageable, SORT_ALIASES);
    }

    /**
     * Validates the name and checks that no other record of the repository has it (ignoring case and accents, D11).
     *
     * @param ownId the record being changed, {@code null} for a new one
     * @throws de.tiktak.grocman.common.error.ValidationException 400 for an invalid name ({@link UniqueNames})
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE}
     */
    static void requireValidUniqueName(NamedRecordRepository<?> repository, String name, @Nullable Long ownId) {
        UniqueNames.requireValidName(NAME_FIELD, name, NamedRecord.NAME_MAX_LENGTH);
        String key = UniqueNames.comparisonKey(name);
        boolean taken = ownId == null ? repository.existsByNormalizedName(key)
                : repository.existsByNormalizedNameAndIdNot(key, ownId);
        if (taken) {
            throw nameNotUnique();
        }
    }

    /** What is wrong with a name itself, whether or not it is taken; empty when it is valid. */
    static List<FieldViolation> nameViolations(String name) {
        try {
            UniqueNames.requireValidName(NAME_FIELD, name, NamedRecord.NAME_MAX_LENGTH);
            return List.of();
        } catch (ValidationException invalid) {
            return invalid.getViolations();
        }
    }

    /**
     * Saves; a race that only the unique constraint of the name catches gets the code of the check before it.
     *
     * @param nameConstraint name of the unique constraint on {@code normalized_name}
     */
    static <T extends NamedRecord> T saveAndFlush(NamedRecordRepository<T> repository, T entity,
            String nameConstraint) {
        return UniqueViolations.translate(() -> repository.saveAndFlush(entity), nameConstraint,
                NamedRecords::nameNotUnique);
    }

    /**
     * Deletes and flushes; a use that the counts missed (a record referencing this one was saved meanwhile, or a module
     * reports no count for a reference) is stopped by a foreign key and gets the record's own code too. A position in a
     * store's product group order is no use: it goes with the record, so one saved meanwhile only asks for a retry.
     *
     * @throws ConflictException 409 when the database refuses the deletion: {@code CONCURRENT_MODIFICATION} because of
     *     an order row, else {@code inUseCode}
     */
    static <T extends NamedRecord> void deleteAndFlush(NamedRecordRepository<T> repository, T entity,
            String inUseCode) {
        try {
            repository.delete(entity);
            repository.flush();
        } catch (DataIntegrityViolationException referenced) {
            throw new ConflictException(isOrderRowReference(referenced)
                    ? ErrorCodes.CONCURRENT_MODIFICATION : inUseCode);
        }
    }

    /** Whether a position in a store's product group order and the deletion of its store or group met. */
    static boolean isOrderRowReference(DataIntegrityViolationException rejected) {
        return ORDER_ROW_FOREIGN_KEYS.stream().anyMatch(name -> UniqueViolations.isViolated(rejected, name));
    }

    /** @throws NotFoundException 404 when there is no such record */
    static <T extends NamedRecord> T find(NamedRecordRepository<T> repository, long id) {
        return repository.findById(id).orElseThrow(NamedRecords::notFound);
    }

    /** @throws ConflictException 409 {@code inUseCode} when the record is used anywhere: deactivate it instead */
    static void requireUnused(UseCounts uses, String inUseCode) {
        if (uses.total() > 0) {
            throw new ConflictException(inUseCode);
        }
    }

    static NotFoundException notFound() {
        return new NotFoundException(ErrorCodes.NOT_FOUND);
    }

    private static ConflictException nameNotUnique() {
        return ConflictException.onField(NAME_FIELD, ErrorCodes.FIELD_NAME_NOT_UNIQUE);
    }
}
