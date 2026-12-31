package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import de.tiktak.grocman.masterdata.persistence.UnitSpecifications;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Units of measurement (FM-U, W07.1, W07.4). Name and abbreviation are each unique ignoring case and accents; a unit
 * in use (conversions, container types and every module reporting through {@link RecordUseCounter}) is only
 * deactivated, never deleted.
 */
@Service
public class UnitService {

    /** Fields of {@link UnitDraft}, as named in the requests. */
    public static final String NAME_FIELD = "name";
    public static final String NAME_PLURAL_FIELD = "namePlural";
    public static final String ABBREVIATION_FIELD = "abbreviation";

    /** Sorting by name, plural or abbreviation sorts by their comparison keys (same order on every database). */
    private static final Map<String, String> SORT_ALIASES = Map.of(NAME_FIELD, "normalizedName", NAME_PLURAL_FIELD,
            "normalizedNamePlural", ABBREVIATION_FIELD, "normalizedAbbreviation");

    private final UnitRepository units;
    private final RecordUses usages;

    UnitService(UnitRepository units, RecordUses usages) {
        this.units = units;
        this.usages = usages;
    }

    /** One page of units matching the filter, each with its use count. */
    @Transactional(readOnly = true)
    public Page<UnitView> list(UnitFilter filter, Pageable pageable) {
        Page<Unit> page = units.findAll(UnitSpecifications.matching(filter),
                SortAliases.replace(pageable, SORT_ALIASES));
        Map<Long, UseCounts> uses = usages.count(RecordKind.UNIT, page.getContent().stream().map(Unit::getId).toList());
        return page.map(unit -> UnitView.of(unit, uses.get(unit.getId()).total()));
    }

    /** @throws NotFoundException 404 when the unit does not exist */
    @Transactional(readOnly = true)
    public UnitView get(long id) {
        return view(find(id));
    }

    /**
     * Finds a shipped unit again, whatever it is called now, e.g. {@link ShippedUnit#GRAM} for the tare weight or the
     * nutrition reference (FM-CT-1, FM-NU-2).
     *
     * @return the unit, also when inactive; empty when the user deleted it
     */
    @Transactional(readOnly = true)
    public Optional<UnitView> findShipped(ShippedUnit shipped) {
        return units.findByShippedUnit(shipped).map(this::view);
    }

    /** The number of the unit {@link #findShipped} finds, without counting its uses. */
    @Transactional(readOnly = true)
    public Optional<Long> findShippedId(ShippedUnit shipped) {
        return units.findByShippedUnit(shipped).map(Unit::getId);
    }

    /**
     * Finds the unit a request names by id or abbreviation (API-C-9); for every amount another module receives. An
     * inactive unit is found as well: whether it may be used is the caller's decision ({@link UnitSummary#active}).
     *
     * @throws ValidationException 400 {@code UNIT_UNKNOWN} on the reference's field when no unit matches,
     *     {@code REQUIRED} when the value is blank
     */
    @Transactional(readOnly = true)
    public UnitSummary requireReferenced(UnitReference reference) {
        return requireReferenced(List.of(reference)).getFirst();
    }

    /**
     * Finds several referenced units at once, reporting every unknown one.
     *
     * @return the units in the order of the references
     * @throws ValidationException as {@link #requireReferenced(UnitReference)}, with one error per failed reference
     */
    @Transactional(readOnly = true)
    public List<UnitSummary> requireReferenced(List<UnitReference> references) {
        ReferencedUnits named = findReferenced(references.stream().map(UnitReference::value).toList());
        List<UnitSummary> found = new ArrayList<>();
        List<FieldViolation> violations = new ArrayList<>();
        for (UnitReference reference : references) {
            Unit unit = named.find(reference, violations);
            if (unit != null) {
                found.add(UnitSummary.of(unit));
            }
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return found;
    }

    /**
     * Reads the units that many entries of a request name (API-C-9), with one query for the ids and one for the
     * abbreviations; {@link ReferencedUnits#find} then gives the unit of each entry or its violation.
     */
    @Transactional(readOnly = true)
    public ReferencedUnits findReferenced(Collection<String> values) {
        return ReferencedUnits.read(values, units);
    }

    /** The unit with this abbreviation, ignoring case and accents, also when inactive. */
    @Transactional(readOnly = true)
    public Optional<UnitSummary> findByAbbreviation(String abbreviation) {
        return units.findByNormalizedAbbreviation(UniqueNames.comparisonKey(abbreviation)).map(UnitSummary::of);
    }

    /**
     * Creates a unit (W07.1).
     *
     * @throws ValidationException 400 for an invalid name, plural or abbreviation
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE}, {@code ABBREVIATION_NOT_UNIQUE}
     */
    @Transactional
    public UnitView create(UnitDraft draft) {
        validate(draft);
        if (units.existsByNormalizedName(UniqueNames.comparisonKey(draft.name()))) {
            throw nameNotUnique();
        }
        if (units.existsByNormalizedAbbreviation(UniqueNames.comparisonKey(draft.abbreviation()))) {
            throw abbreviationNotUnique();
        }
        return view(saveAndFlush(new Unit(draft)));
    }

    /**
     * Replaces every field of a unit (W07.1). Deactivating is how a unit in use is retired.
     *
     * @throws NotFoundException 404 when the unit does not exist
     * @throws ValidationException 400 as for {@link #create}
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} for a stale version, {@code NAME_NOT_UNIQUE},
     *     {@code ABBREVIATION_NOT_UNIQUE}
     */
    @Transactional
    public UnitView update(long id, long version, UnitDraft draft) {
        Unit unit = find(id);
        OptimisticLocking.verify(version, unit);
        validate(draft);
        if (units.existsByNormalizedNameAndIdNot(UniqueNames.comparisonKey(draft.name()), id)) {
            throw nameNotUnique();
        }
        if (units.existsByNormalizedAbbreviationAndIdNot(UniqueNames.comparisonKey(draft.abbreviation()), id)) {
            throw abbreviationNotUnique();
        }
        unit.apply(draft);
        return view(saveAndFlush(unit));
    }

    /**
     * Deletes a unit that is not used (W07.4).
     *
     * @throws NotFoundException 404 when the unit does not exist
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} for a stale version, {@code UNIT_IN_USE} when
     *     something uses it, also when a use was added concurrently: deactivate it instead
     */
    @Transactional
    public void delete(long id, long version) {
        Unit unit = find(id);
        OptimisticLocking.verify(version, unit);
        NamedRecords.requireUnused(usages.count(RecordKind.UNIT, id), ErrorCodes.UNIT_IN_USE);
        try {
            units.delete(unit);
            units.flush();
        } catch (DataIntegrityViolationException concurrentUse) {
            throw new ConflictException(ErrorCodes.UNIT_IN_USE);
        }
    }

    private static void validate(UnitDraft draft) {
        UniqueNames.requireValidName(NAME_FIELD, draft.name(), Unit.NAME_MAX_LENGTH);
        UniqueNames.requireValidFreeName(NAME_PLURAL_FIELD, draft.namePlural(), Unit.NAME_MAX_LENGTH);
        UniqueNames.requireValidName(ABBREVIATION_FIELD, draft.abbreviation(), Unit.ABBREVIATION_MAX_LENGTH);
        if (ReferencedUnits.isId(UniqueNames.comparisonKey(draft.abbreviation()))) {
            throw new ValidationException(new FieldViolation(ABBREVIATION_FIELD,
                    ErrorCodes.FIELD_ABBREVIATION_NUMERIC));
        }
    }

    /** Saves; a race that only the database's unique constraints catch gets the code of the check before it. */
    private Unit saveAndFlush(Unit unit) {
        return UniqueViolations.translate(() -> UniqueViolations.translate(() -> units.saveAndFlush(unit),
                UnitConstraints.UNIT_NAME, UnitService::nameNotUnique),
                UnitConstraints.UNIT_ABBREVIATION, UnitService::abbreviationNotUnique);
    }

    private static ConflictException nameNotUnique() {
        return ConflictException.onField(NAME_FIELD, ErrorCodes.FIELD_NAME_NOT_UNIQUE);
    }

    private static ConflictException abbreviationNotUnique() {
        return ConflictException.onField(ABBREVIATION_FIELD, ErrorCodes.FIELD_ABBREVIATION_NOT_UNIQUE);
    }

    private Unit find(long id) {
        return units.findById(id).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }

    private UnitView view(Unit unit) {
        return UnitView.of(unit, usages.count(RecordKind.UNIT, unit.getId()).total());
    }
}
