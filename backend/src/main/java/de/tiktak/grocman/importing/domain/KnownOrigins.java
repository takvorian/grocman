package de.tiktak.grocman.importing.domain;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** Which records of one kind earlier imports have brought, and which GrocMan records they became (FM-IMP-1). */
final class KnownOrigins {

    private final Map<String, ImportMapping> byExternalId;
    private final Set<Long> created;

    KnownOrigins(List<ImportMapping> mappings) {
        byExternalId = mappings.stream().collect(Collectors.toMap(ImportMapping::getExternalId, Function.identity()));
        created = mappings.stream().filter(ImportMapping::isRecordCreated).map(ImportMapping::getInternalId)
                .collect(Collectors.toUnmodifiableSet());
    }

    @Nullable ImportMapping of(SourceRef record) {
        return byExternalId.get(record.externalId());
    }

    /** The GrocMan record a record with this number in the source became; it may have been deleted since. */
    @Nullable Long idOf(long number) {
        ImportMapping mapping = byExternalId.get(Long.toString(number));
        return mapping == null ? null : mapping.getInternalId();
    }

    /**
     * The GrocMan records that are still there, by the numbers of the source, whatever has become of their rows since:
     * the one answer to what a record is that a stage does not take over this time.
     *
     * @param existing all records of GrocMan of this kind
     */
    Map<Long, Long> idsAmong(Set<Long> existing) {
        return byExternalId.values().stream().filter(mapping -> existing.contains(mapping.getInternalId()))
                .collect(Collectors.toMap(mapping -> Long.valueOf(mapping.getExternalId()),
                        ImportMapping::getInternalId));
    }

    /** The GrocMan records by the numbers of the source. */
    Map<String, Long> internalIds() {
        return byExternalId.values().stream()
                .collect(Collectors.toMap(ImportMapping::getExternalId, ImportMapping::getInternalId));
    }

    /**
     * Whether an import created this record of GrocMan. A property of that record: it stays the import's when the
     * source has its counterpart under another number since.
     */
    boolean isCreatedByImport(long internalId) {
        return created.contains(internalId);
    }

    /** The number in the source a record of GrocMan was last imported from; {@code null} when it never was. */
    @Nullable String latestOf(long internalId) {
        return byExternalId.values().stream().filter(mapping -> mapping.getInternalId() == internalId)
                .max(Comparator.comparing(ImportMapping::getId)).map(ImportMapping::getExternalId).orElse(null);
    }

    /** The latest time a record of the source could not be fetched, 0 for never. */
    long lastMissedTurn() {
        return byExternalId.values().stream().map(ImportMapping::getMissedTurn).filter(Objects::nonNull)
                .mapToLong(Long::longValue).max().orElse(0);
    }

    /** Records of GrocMan that still exist but that none of the source's records is any more. */
    long goneInSource(Predicate<String> isInSource, Collection<Long> existing) {
        Set<Long> present = byExternalId.values().stream()
                .filter(mapping -> isInSource.test(mapping.getExternalId())).map(ImportMapping::getInternalId)
                .collect(Collectors.toSet());
        return byExternalId.values().stream().map(ImportMapping::getInternalId).distinct()
                .filter(existing::contains).filter(id -> !present.contains(id)).count();
    }
}
