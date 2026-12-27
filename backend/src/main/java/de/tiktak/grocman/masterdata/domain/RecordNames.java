package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NameCandidates;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.persistence.LocationRepository;
import de.tiktak.grocman.masterdata.persistence.NamedRecordRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.StoreRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds the records that scripts name instead of giving their ids (API-SCRIPT-2). Names are compared by the comparison
 * key, like their uniqueness. A name counts when it names exactly one active record; nothing is ever guessed. No entity
 * is loaded, so a caller can still lock the records afterwards and see them as they are then.
 */
@Service
public class RecordNames {

    /** Most records named for a name that is unknown. */
    static final int MAX_CANDIDATES = 10;

    private final ProductRepository products;
    private final UnitRepository units;
    private final LocationRepository locations;
    private final StoreRepository stores;

    RecordNames(ProductRepository products, UnitRepository units, LocationRepository locations,
            StoreRepository stores) {
        this.products = products;
        this.units = units;
        this.locations = locations;
        this.stores = stores;
    }

    /**
     * The ids of the records, with a fixed number of queries per kind of record however many names.
     *
     * @param names each of a field of its own; products, units, locations and stores
     * @return by the field of the name
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code NAME_NOT_RESOLVED} with every name that
     *     does not name exactly one active record: {@code NAME_UNKNOWN}, {@code NAME_AMBIGUOUS} or
     *     {@code REFERENCE_INACTIVE} on its field, and its candidates
     */
    @Transactional(readOnly = true)
    public Map<String, Long> resolve(List<RecordName> names) {
        Map<RecordKind, List<NamedKey>> found = new EnumMap<>(RecordKind.class);
        names.stream().collect(Collectors.groupingBy(RecordName::kind, Collectors.mapping(
                name -> UniqueNames.comparisonKey(name.name()), Collectors.toSet())))
                .forEach((kind, keys) -> found.put(kind, withKeys(kind, keys)));
        Map<String, Long> ids = new HashMap<>();
        List<Unresolved> unresolved = new ArrayList<>();
        for (RecordName name : names) {
            List<NamedKey> matches = matches(name, found.get(name.kind()));
            List<NamedKey> active = matches.stream().filter(NamedKey::active).toList();
            if (active.size() == 1) {
                ids.put(name.field(), active.getFirst().id());
            } else {
                unresolved.add(new Unresolved(name, active, !matches.isEmpty()));
            }
        }
        if (!unresolved.isEmpty()) {
            throw refusal(unresolved);
        }
        return ids;
    }

    /**
     * @param active the active records with the name: none or several
     * @param known whether any record has it, even an inactive one
     */
    private record Unresolved(RecordName name, List<NamedKey> active, boolean known) {

        FieldViolation violation() {
            if (!known) {
                return new FieldViolation(name.field(), ErrorCodes.FIELD_NAME_UNKNOWN);
            }
            return new FieldViolation(name.field(), active.isEmpty() ? ErrorCodes.FIELD_REFERENCE_INACTIVE
                    : ErrorCodes.FIELD_NAME_AMBIGUOUS);
        }
    }

    /** Each record once, also a unit whose name and abbreviation are the same. */
    private static List<NamedKey> matches(RecordName name, List<NamedKey> found) {
        String key = UniqueNames.comparisonKey(name.name());
        return List.copyOf(found.stream().filter(named -> named.key().equals(key))
                .collect(Collectors.toMap(NamedKey::id, named -> named, (first, _) -> first)).values());
    }

    private NamesNotResolvedException refusal(List<Unresolved> unresolved) {
        Map<RecordKind, List<NamedKey>> active = new EnumMap<>(RecordKind.class);
        unresolved.stream().filter(next -> next.active().isEmpty()).map(next -> next.name().kind()).distinct()
                .forEach(kind -> active.put(kind, activeOf(kind)));
        return new NamesNotResolvedException(unresolved.stream().map(Unresolved::violation).toList(),
                unresolved.stream().map(next -> new NameCandidates(next.name().field(), candidates(
                        next.active().isEmpty() ? similar(next.name(), active.get(next.name().kind()))
                                : next.active().stream().sorted(Comparator.comparing(NamedKey::id))))).toList());
    }

    private static List<NameCandidates.NameCandidate> candidates(Stream<NamedKey> records) {
        return records.map(named -> new NameCandidates.NameCandidate(named.id(), named.name())).distinct()
                .limit(MAX_CANDIDATES).toList();
    }

    /** Records whose name contains the given one or is a part of it; the closest in length first. */
    private static Stream<NamedKey> similar(RecordName name, List<NamedKey> active) {
        String key = UniqueNames.comparisonKey(name.name());
        return active.stream().filter(named -> named.key().contains(key) || key.contains(named.key()))
                .sorted(Comparator.comparingInt((NamedKey named) -> Math.abs(named.key().length() - key.length()))
                        .thenComparing(NamedKey::key).thenComparing(NamedKey::id));
    }

    private List<NamedKey> withKeys(RecordKind kind, Set<String> keys) {
        return kind == RecordKind.UNIT ? union(units.findByNameKeys(keys), units.findByAbbreviationKeys(keys))
                : repository(kind).findByNameKeys(keys);
    }

    private List<NamedKey> activeOf(RecordKind kind) {
        return kind == RecordKind.UNIT ? units.findActiveNameKeys() : repository(kind).findActiveNameKeys();
    }

    private static List<NamedKey> union(Collection<NamedKey> first, Collection<NamedKey> second) {
        return Stream.concat(first.stream(), second.stream()).toList();
    }

    private NamedRecordRepository<?> repository(RecordKind kind) {
        return switch (kind) {
            case PRODUCT -> products;
            case LOCATION -> locations;
            case STORE -> stores;
            default -> throw new IllegalArgumentException("Scripts do not name records of the kind " + kind);
        };
    }
}
