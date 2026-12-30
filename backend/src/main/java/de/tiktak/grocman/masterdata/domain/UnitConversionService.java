package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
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
        return saveForProducts(List.of(new OfProduct(productId, null, 0, draft))).getFirst();
    }

    /**
     * A conversion of a product to save.
     *
     * @param id {@code null}: a new one
     * @param version the one it was read with; without meaning for a new one
     */
    record OfProduct(long productId, @Nullable Long id, long version, ConversionDraft draft) {
    }

    /**
     * Creates and changes conversions of many products with a fixed number of queries, each by the rules of
     * {@link #createForProduct} or {@link #update}. The first one that breaks a rule refuses all.
     *
     * @return in the same order
     */
    @Transactional
    List<ConversionView> saveForProducts(List<OfProduct> all) {
        Set<Long> productIds = all.stream().map(OfProduct::productId).collect(Collectors.toSet());
        Map<Long, Product> owners = byId(products.findLockedByIdIn(productIds));
        Map<Long, Unit> named = byId(units.findAllById(all.stream().map(OfProduct::draft)
                .flatMap(draft -> Stream.of(draft.fromUnitId(), draft.toUnitId())).collect(Collectors.toSet())));
        Map<Long, UnitConversion> present = byId(
                conversions.findByScopeTypeAndScopeOwnerIdIn(ConversionScope.PRODUCT, productIds));
        Map<PairOfProduct, @Nullable Long> pairs = new HashMap<>();
        present.values().forEach(conversion -> pairs.put(PairOfProduct.of(conversion), conversion.getId()));
        List<UnitConversion> changed = new ArrayList<>();
        for (OfProduct next : all) {
            Product product = owners.get(next.productId());
            if (product == null) {
                throw new ValidationException(new FieldViolation(ConversionContexts.PRODUCT_FIELD,
                        ErrorCodes.FIELD_UNKNOWN_ID));
            }
            UnitConversion conversion = next.id() == null ? null : present.get(next.id());
            if (next.id() != null) {
                OptimisticLocking.verify(next.version(), found(Optional.ofNullable(conversion)));
            }
            Units pair = requireUnits(next.draft(), id -> Optional.ofNullable(named.get(id)));
            PairOfProduct key = PairOfProduct.of(next);
            if (pairs.containsKey(key) && !(next.id() != null && next.id().equals(pairs.get(key)))) {
                throw new ConflictException(ErrorCodes.CONVERSION_EXISTS);
            }
            if (conversion == null) {
                conversion = UnitConversion.ofProduct(product, pair.from(), pair.to(), next.draft().factor(),
                        next.draft().note());
            } else {
                pairs.remove(PairOfProduct.of(conversion));
                conversion.change(pair.from(), pair.to(), next.draft().factor(), next.draft().note());
            }
            pairs.put(key, next.id());
            changed.add(conversion);
        }
        saveAndFlush(changed.stream().filter(conversion -> conversion.getId() != null).toList());
        saveAndFlush(changed.stream().filter(conversion -> conversion.getId() == null).toList()); // pairs given up
        return changed.stream().map(ConversionView::of).toList();
    }

    /** What the unique constraint allows once. */
    private record PairOfProduct(long productId, long lowUnitId, long highUnitId) {

        private static PairOfProduct of(UnitConversion conversion) {
            return new PairOfProduct(conversion.getScopeOwnerId(), conversion.getLowUnitId(),
                    conversion.getHighUnitId());
        }

        private static PairOfProduct of(OfProduct planned) {
            return new PairOfProduct(planned.productId(),
                    Math.min(planned.draft().fromUnitId(), planned.draft().toUnitId()),
                    Math.max(planned.draft().fromUnitId(), planned.draft().toUnitId()));
        }
    }

    private static <T extends BaseEntity> Map<Long, T> byId(List<T> entities) {
        return entities.stream().collect(Collectors.toMap(BaseEntity::getId, Function.identity()));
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
        return requireUnits(draft, units::findById);
    }

    private static Units requireUnits(ConversionDraft draft, Function<Long, Optional<Unit>> unit) {
        Optional<Unit> from = unit.apply(draft.fromUnitId());
        Optional<Unit> to = unit.apply(draft.toUnitId());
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
        return translated(() -> conversions.saveAndFlush(conversion));
    }

    private void saveAndFlush(List<UnitConversion> changed) {
        if (!changed.isEmpty()) {
            translated(() -> conversions.saveAllAndFlush(changed));
        }
    }

    private static <T> T translated(Supplier<T> write) {
        return ReferenceDeletions.translate(() -> UniqueViolations.translate(write, UnitConstraints.CONVERSION_PAIR,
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
        return found(conversions.findById(id));
    }

    private static UnitConversion found(Optional<UnitConversion> conversion) {
        return conversion.orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
    }
}
