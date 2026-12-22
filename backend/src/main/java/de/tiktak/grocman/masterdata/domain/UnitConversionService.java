package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionSpecifications;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Unit conversions (FM-U-1, FM-U-2; W07.2, W07.3). This service maintains the global ones; conversions of a product or
 * a barcode are maintained with the product (M1-B3) and listed here like every other.
 */
@Service
public class UnitConversionService {

    /** Fields of {@link ConversionDraft}, as named in the requests. */
    public static final String FROM_UNIT_FIELD = "fromUnitId";
    public static final String TO_UNIT_FIELD = "toUnitId";

    /** Sort properties of the list naming a unit (W07.3). */
    public static final String FROM_UNIT_SORT = "fromUnit";
    public static final String TO_UNIT_SORT = "toUnit";

    /** Sorting by a unit sorts by the comparison key of its name, like the unit list. */
    private static final Map<String, String> SORT_ALIASES = Map.of(FROM_UNIT_SORT, "fromUnit.normalizedName",
            TO_UNIT_SORT, "toUnit.normalizedName");

    private final UnitConversionRepository conversions;
    private final UnitRepository units;

    UnitConversionService(UnitConversionRepository conversions, UnitRepository units) {
        this.conversions = conversions;
        this.units = units;
    }

    /** One page of conversions matching the filter; sortable by {@value #FROM_UNIT_SORT}/{@value #TO_UNIT_SORT}. */
    @Transactional(readOnly = true)
    public Page<ConversionView> list(ConversionFilter filter, Pageable pageable) {
        return conversions.findAll(UnitConversionSpecifications.matching(filter),
                SortAliases.replace(pageable, SORT_ALIASES)).map(ConversionView::of);
    }

    /** @throws NotFoundException 404 when the conversion does not exist */
    @Transactional(readOnly = true)
    public ConversionView get(long id) {
        return ConversionView.of(find(id));
    }

    /**
     * Creates a global conversion (FM-U-1).
     *
     * @throws ValidationException 400 {@code UNIT_UNKNOWN} on {@code fromUnitId}/{@code toUnitId}, {@code SAME_UNIT}
     *     on {@code toUnitId}
     * @throws ConflictException 409 {@code CONVERSION_EXISTS} when a global conversion for the pair exists, in either
     *     direction (also when a concurrent request created it first)
     */
    @Transactional
    public ConversionView createGlobal(ConversionDraft draft) {
        Units pair = requireUnits(draft);
        UnitConversion conversion = UnitConversion.global(pair.from(), pair.to(), draft.factor(), draft.note());
        if (conversions.existsByScopeTypeAndScopeOwnerIdAndLowUnitIdAndHighUnitId(conversion.getScopeType(),
                conversion.getScopeOwnerId(), conversion.getLowUnitId(), conversion.getHighUnitId())) {
            throw new ConflictException(ErrorCodes.CONVERSION_EXISTS);
        }
        return ConversionView.of(saveAndFlush(conversion));
    }

    /**
     * Replaces units, factor and note of a conversion; its scope stays.
     *
     * @throws NotFoundException 404 when the conversion does not exist
     * @throws ValidationException 400 as for {@link #createGlobal}
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} for a stale version, {@code CONVERSION_EXISTS}
     *     when the scope has another conversion for the new pair
     */
    @Transactional
    public ConversionView update(long id, long version, ConversionDraft draft) {
        UnitConversion conversion = find(id);
        OptimisticLocking.verify(version, conversion);
        Units pair = requireUnits(draft);
        // checked before the change: the query would flush the changed pair first
        if (conversions.existsByScopeTypeAndScopeOwnerIdAndLowUnitIdAndHighUnitIdAndIdNot(conversion.getScopeType(),
                conversion.getScopeOwnerId(), Math.min(draft.fromUnitId(), draft.toUnitId()),
                Math.max(draft.fromUnitId(), draft.toUnitId()), id)) {
            throw new ConflictException(ErrorCodes.CONVERSION_EXISTS);
        }
        conversion.change(pair.from(), pair.to(), draft.factor(), draft.note());
        return ConversionView.of(saveAndFlush(conversion));
    }

    /**
     * Deletes a conversion. Amounts already stored are not affected: they were converted when they were booked.
     *
     * @throws NotFoundException 404 when the conversion does not exist
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} for a stale version
     */
    @Transactional
    public void delete(long id, long version) {
        UnitConversion conversion = find(id);
        OptimisticLocking.verify(version, conversion);
        conversions.delete(conversion);
        conversions.flush();
    }

    private record Units(Unit from, Unit to) {
    }

    private Units requireUnits(ConversionDraft draft) {
        Optional<Unit> from = units.findById(draft.fromUnitId());
        Optional<Unit> to = units.findById(draft.toUnitId());
        List<FieldViolation> violations = new ArrayList<>();
        if (from.isEmpty()) {
            violations.add(new FieldViolation(FROM_UNIT_FIELD, ErrorCodes.FIELD_UNIT_UNKNOWN));
        }
        if (to.isEmpty()) {
            violations.add(new FieldViolation(TO_UNIT_FIELD, ErrorCodes.FIELD_UNIT_UNKNOWN));
        } else if (draft.fromUnitId() == draft.toUnitId()) {
            violations.add(new FieldViolation(TO_UNIT_FIELD, ErrorCodes.FIELD_SAME_UNIT));
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return new Units(from.orElseThrow(), to.orElseThrow());
    }

    /** Saves; a race that only the database's unique constraint catches gets the code of the check before it. */
    private UnitConversion saveAndFlush(UnitConversion conversion) {
        try {
            return conversions.saveAndFlush(conversion);
        } catch (DataIntegrityViolationException rejected) {
            if (UnitConstraints.isViolated(rejected, UnitConstraints.CONVERSION_PAIR)) {
                throw new ConflictException(ErrorCodes.CONVERSION_EXISTS);
            }
            throw rejected;
        }
    }

    private UnitConversion find(long id) {
        return conversions.findById(id).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }
}
