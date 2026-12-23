package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitConversionSpecifications;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Unit conversions (FM-U-1, FM-U-2; W04.3, W07.2, W07.3). This service maintains the global ones and those of a
 * product; the conversion of a barcode follows from its content ({@link ProductBarcodeService}) and is only listed
 * here.
 *
 * <p>Creating a conversion of a product locks the product, so that it cannot be deleted meanwhile. No isolation is
 * required of a caller with a transaction of its own: what a check could miss, the unique constraint refuses.
 */
@Service
public class UnitConversionService {

    /** Fields of {@link ConversionDraft}, as named in the requests. */
    public static final String FROM_UNIT_FIELD = "fromUnitId";
    public static final String TO_UNIT_FIELD = "toUnitId";

    /** The foreign keys to the units of a conversion; its product or barcode is locked. */
    static final List<String> REFERENCE_FOREIGN_KEYS = List.of("fk_unit_conversion_from_unit",
            "fk_unit_conversion_to_unit");

    /** Sort properties of the list naming a unit (W07.3). */
    public static final String FROM_UNIT_SORT = "fromUnit";
    public static final String TO_UNIT_SORT = "toUnit";

    /** Sorting by a unit sorts by the comparison key of its name, like the unit list. */
    private static final Map<String, String> SORT_ALIASES = Map.of(FROM_UNIT_SORT, "fromUnit.normalizedName",
            TO_UNIT_SORT, "toUnit.normalizedName");

    private final UnitConversionRepository conversions;
    private final UnitRepository units;
    private final ProductRepository products;

    UnitConversionService(UnitConversionRepository conversions, UnitRepository units, ProductRepository products) {
        this.conversions = conversions;
        this.units = units;
        this.products = products;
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
     *     direction (also when a concurrent request created it first), {@code CONCURRENT_MODIFICATION} when a unit was
     *     deleted meanwhile
     */
    @Transactional
    public ConversionView createGlobal(ConversionDraft draft) {
        Units pair = requireUnits(draft);
        return create(UnitConversion.global(pair.from(), pair.to(), draft.factor(), draft.note()));
    }

    /**
     * Creates a conversion of a product (FM-U-1); its children inherit it (FM-U-3).
     *
     * @throws ValidationException 400 {@code UNKNOWN_ID} on {@code productId}, else as for {@link #createGlobal}
     * @throws ConflictException 409 {@code CONVERSION_EXISTS} when the product has a conversion for the pair, in either
     *     direction, else as for {@link #createGlobal}
     */
    @Transactional
    public ConversionView createForProduct(long productId, ConversionDraft draft) {
        Product product = products.findLockedByIdIn(List.of(productId)).stream().findFirst()
                .orElseThrow(() -> new ValidationException(new FieldViolation(ConversionContexts.PRODUCT_FIELD,
                        ErrorCodes.FIELD_UNKNOWN_ID)));
        Units pair = requireUnits(draft);
        return create(UnitConversion.ofProduct(product, pair.from(), pair.to(), draft.factor(), draft.note()));
    }

    private ConversionView create(UnitConversion conversion) {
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
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} for a stale version or a unit deleted meanwhile,
     *     {@code CONVERSION_EXISTS} when the scope has another conversion for the new pair
     * @throws BusinessRuleException 422 {@code BARCODE_CONVERSION_READ_ONLY}
     */
    @Transactional
    public ConversionView update(long id, long version, ConversionDraft draft) {
        UnitConversion conversion = findChangeable(id);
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
     * @throws BusinessRuleException 422 {@code BARCODE_CONVERSION_READ_ONLY}
     */
    @Transactional
    public void delete(long id, long version) {
        UnitConversion conversion = findChangeable(id);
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
        return ReferenceDeletions.translate(() -> UniqueViolations.translate(
                () -> conversions.saveAndFlush(conversion), UnitConstraints.CONVERSION_PAIR,
                () -> new ConflictException(ErrorCodes.CONVERSION_EXISTS)), REFERENCE_FOREIGN_KEYS);
    }

    /** FM-P-4: the conversion of a barcode changes only with the barcode. */
    private UnitConversion findChangeable(long id) {
        UnitConversion conversion = find(id);
        if (conversion.getScopeType() == ConversionScope.BARCODE) {
            throw new BusinessRuleException(ErrorCodes.BARCODE_CONVERSION_READ_ONLY);
        }
        return conversion;
    }

    private UnitConversion find(long id) {
        return conversions.findById(id).orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }
}
