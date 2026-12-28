package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Products that get another stock unit (FM-U-6). A product with stock or bookings can only get one its present unit
 * converts into: every open entry, or in one way when there is only a history. Its stock follows
 * ({@link StockUnitFollower}), its bookings keep their unit. Amounts of the product that are in the stock unit are
 * converted unless the request names them ({@link NamedAmounts}); one that does not convert refuses the change too,
 * with or without stock: no number changes its meaning silently.
 *
 * <p>Nor does the change take a barcode its conversion "1 package = content" (FM-P-4, {@link BarcodeConversions}): the
 * stock is converted with it and past prices are read with it. The unit that stands for the package must therefore stay
 * the same, as the purchase unit where it was the stock unit.
 */
@Component
class StockUnitChanges {

    static final String QUICK_CONSUME_FIELD = "quickConsumeAmount";
    /** What refuses only the change of the stock unit, with the code of the answer; the first one found counts. */
    private static final Map<String, String> REFUSALS = refusals();

    private final UnitRepository units;
    private final UnitConversionRepository conversions;
    private final RecordUses uses;
    private final UnitConversionResolver resolver;
    private final StockUnitFollower stock;

    StockUnitChanges(UnitRepository units, UnitConversionRepository conversions, RecordUses uses,
            UnitConversionResolver resolver, StockUnitFollower stock) {
        this.units = units;
        this.conversions = conversions;
        this.uses = uses;
        this.resolver = resolver;
        this.stock = stock;
    }

    private static Map<String, String> refusals() {
        Map<String, String> refusals = new LinkedHashMap<>();
        refusals.put(ErrorCodes.PACKAGE_UNIT_REQUIRED, ErrorCodes.PACKAGE_UNIT_REQUIRED);
        refusals.put(ErrorCodes.STOCK_UNIT_NOT_CONVERTIBLE, ErrorCodes.STOCK_UNIT_NOT_CONVERTIBLE);
        refusals.put(ErrorCodes.CONVERSION_NOT_FOUND, ErrorCodes.STOCK_UNIT_NOT_CONVERTIBLE); // of an amount
        refusals.put(ErrorCodes.STOCK_UNIT_OUT_OF_RANGE, ErrorCodes.STOCK_UNIT_OUT_OF_RANGE);
        return refusals;
    }

    /**
     * What becomes of the products among these that get another stock unit, by their ids.
     *
     * @param subjects each product at most once
     */
    Map<Long, Outcome> outcomes(List<ProductRules.Subject> subjects) {
        Map<Long, Unit> named = namedUnits(subjects);
        List<StockUnitChange> changes = of(subjects, named);
        if (changes.isEmpty()) {
            return Map.of();
        }
        Map<Long, Unit> lost = lostPackages(subjects, named);
        Map<Long, ConvertedStock> converted = convertedStock(changes);
        return changes.stream().map(change -> new Outcome(change, lost.get(change.product().getId()),
                        converted.get(change.product().getId())))
                .collect(Collectors.toMap(outcome -> outcome.change().product().getId(), Function.identity()));
    }

    /** The stock of the products that have any or had some. */
    private Map<Long, ConvertedStock> convertedStock(List<StockUnitChange> changes) {
        Map<Long, UseCounts> counts = uses.count(RecordKind.PRODUCT, changes.stream()
                .map(change -> change.product().getId()).toList());
        List<StockUnitChange> booked = changes.stream()
                .filter(change -> hasStock(counts.get(change.product().getId()))).toList();
        List<ConvertedStock> converted = booked.isEmpty() ? List.of() : stock.convert(booked);
        return IntStream.range(0, booked.size()).boxed()
                .collect(Collectors.toMap(index -> booked.get(index).product().getId(), converted::get));
    }

    private static boolean hasStock(@Nullable UseCounts counts) {
        return counts != null
                && counts.of(RecordUse.PRODUCT_STOCK_ENTRIES) + counts.of(RecordUse.PRODUCT_BOOKINGS) > 0;
    }

    /**
     * The unit of the packages of each product whose barcodes would lose a conversion, because another unit or none
     * would stand for the package. A unit that does not exist is refused elsewhere.
     *
     * <p>Known limit: only products that change their stock unit here are judged. A save that changes the purchase unit
     * alone takes the conversions of the barcodes away or gives them to another unit (FM-P-4), and two saves together
     * lose what this refuses in one:
     *
     * <ul>
     *   <li>Stock unit pack, barcode of 400 g, bought with prices. First the stock unit becomes gram with the pack as
     *       purchase unit, then the purchase unit is cleared or changed: the prices recorded in packs cannot be read in
     *       grams until the pack is the purchase unit again.</li>
     *   <li>Stock unit pack, barcode of 400 g, and a conversion of the product that contradicts it (1 pack = 500 g).
     *       First the purchase unit becomes gram, which takes the conversion of the barcode away, then the stock unit
     *       becomes gram: the entries are converted with 500 g for each pack, and that stays wrong.</li>
     * </ul>
     */
    private Map<Long, Unit> lostPackages(List<ProductRules.Subject> subjects, Map<Long, Unit> named) {
        Map<Long, ProductLinks> changed = subjects.stream().filter(ProductRules.Subject::changesStockUnit)
                .filter(subject -> named.keySet().containsAll(unitIds(subject).toList()))
                .collect(Collectors.toMap(subject -> subject.current().getId(), subject -> subject.draft().links()));
        Map<Long, Unit> lost = new HashMap<>();
        for (UnitConversion conversion : conversions.findOfBarcodesByProductIds(changed.keySet())) {
            Long productId = conversion.getProductBarcode().getProduct().getId();
            ProductLinks links = changed.get(productId);
            Unit purchaseUnit = links.purchaseUnitId() == null ? null : named.get(links.purchaseUnitId());
            Unit kept = BarcodeConversions.packageUnit(purchaseUnit, named.get(links.stockUnitId()));
            if (!conversion.getFromUnit().equals(kept)) {
                lost.putIfAbsent(productId, conversion.getFromUnit());
            }
        }
        return lost;
    }

    /**
     * What becomes of one product.
     *
     * @param lostPackage the unit of its packages, if its barcodes would lose their conversions
     * @param stock {@code null}: it never had any
     */
    record Outcome(StockUnitChange change, @Nullable Unit lostPackage, @Nullable ConvertedStock stock) {

        /** What refuses the change; the stock is only judged when the packages keep their unit. */
        List<FieldViolation> violations() {
            if (lostPackage != null) {
                return List.of(new FieldViolation(ProductReferenceFinder.PURCHASE_UNIT_FIELD,
                        ErrorCodes.PACKAGE_UNIT_REQUIRED, lostPackage.getName(), change.newUnit().getName(),
                        change.product().getName()));
            }
            return stock == null || stock.refusal() == null ? List.of()
                    : List.of(refused(ProductReferenceFinder.STOCK_UNIT_FIELD, stock.refusal(), change));
        }

        /** Stores the stock in the new unit. */
        Runnable store() {
            return stock == null ? () -> { } : stock.store();
        }
    }

    /** The changes of the stock unit among these, for units that exist; another one is refused elsewhere. */
    private static List<StockUnitChange> of(List<ProductRules.Subject> subjects, Map<Long, Unit> named) {
        return subjects.stream().filter(ProductRules.Subject::changesStockUnit)
                .filter(subject -> named.containsKey(subject.draft().links().stockUnitId()))
                .map(subject -> new StockUnitChange(subject.current(),
                        named.get(subject.draft().links().stockUnitId()))).toList();
    }

    /** The new stock and purchase units of the products that get another stock unit, as far as they exist. */
    private Map<Long, Unit> namedUnits(List<ProductRules.Subject> subjects) {
        Set<Long> ids = subjects.stream().filter(ProductRules.Subject::changesStockUnit)
                .flatMap(StockUnitChanges::unitIds).collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of() : units.findAllById(ids).stream()
                .collect(Collectors.toMap(Unit::getId, Function.identity()));
    }

    private static Stream<Long> unitIds(ProductRules.Subject subject) {
        ProductLinks links = subject.draft().links();
        return Stream.of(links.stockUnitId(), links.purchaseUnitId()).filter(Objects::nonNull);
    }

    /** One amount of a product that follows its stock unit. */
    private record Following(int row, String field, BigDecimal amount, StockUnitChange change) {

        private ConversionQuery query() {
            return new ConversionQuery(amount, change.product().getStockUnit().getId(), change.newUnit().getId());
        }
    }

    /**
     * The rows with the amounts that follow the stock unit converted, by the conversions of the product: which of its
     * packages an amount means, nobody knows.
     *
     * @param violations gets {@code CONVERSION_NOT_FOUND} on an amount that does not convert and
     *     {@code STOCK_UNIT_OUT_OF_RANGE} on one that cannot be stored in the new unit
     */
    List<ProductBatch.Row> withConvertedAmounts(List<ProductBatch.Row> rows,
            List<ProductBatch.RowViolation> violations) {
        List<Following> following = following(rows);
        if (following.isEmpty()) {
            return rows;
        }
        Iterator<Resolution> resolutions = resolver.tryResolveEach(following.stream().map(Following::query).toList(),
                following.stream().map(next -> ConversionContexts.of(next.change().product(), null)).toList())
                .iterator();
        Map<Integer, ProductAmounts> amounts = new HashMap<>();
        rows.forEach(row -> amounts.put(row.index(), row.draft().amounts()));
        for (Following next : following) {
            switch (resolutions.next()) {
                case Resolution.Resolved resolved -> amounts.computeIfPresent(next.row(),
                        (_, before) -> with(before, next.field(), resolved.result().result()));
                case Resolution.OutOfRange _ -> violations.add(new ProductBatch.RowViolation(next.row(),
                        refused(next.field(), ErrorCodes.STOCK_UNIT_OUT_OF_RANGE, next.change())));
                case Resolution.NoPath _ -> violations.add(new ProductBatch.RowViolation(next.row(),
                        refused(next.field(), ErrorCodes.CONVERSION_NOT_FOUND, next.change())));
            }
        }
        return rows.stream().map(row -> row.withDraft(row.draft().withAmounts(amounts.get(row.index())))).toList();
    }

    private List<Following> following(List<ProductBatch.Row> rows) {
        List<ProductRules.Subject> subjects = rows.stream().map(ProductBatch.Row::subject).toList();
        Map<Long, StockUnitChange> changes = of(subjects, namedUnits(subjects)).stream()
                .collect(Collectors.toMap(change -> change.product().getId(), Function.identity()));
        List<Following> following = new ArrayList<>();
        for (ProductBatch.Row row : rows) {
            StockUnitChange change = row.current() == null ? null : changes.get(row.current().getId());
            if (change != null) {
                ProductAmounts amounts = row.draft().amounts();
                if (!row.named().quickConsumeAmount() && amounts.quickConsumeAmount() != null) {
                    following.add(new Following(row.index(), QUICK_CONSUME_FIELD, amounts.quickConsumeAmount(),
                            change));
                }
                if (!row.named().minStockAmount() && amounts.minStockAmount() != null) {
                    following.add(new Following(row.index(), ProductService.MIN_STOCK_FIELD,
                            amounts.minStockAmount(), change));
                }
            }
        }
        return following;
    }

    private static ProductAmounts with(ProductAmounts amounts, String field, BigDecimal converted) {
        return Objects.equals(field, QUICK_CONSUME_FIELD)
                ? new ProductAmounts(converted, amounts.minStockAmount(), amounts.tareWeight())
                : new ProductAmounts(amounts.quickConsumeAmount(), converted, amounts.tareWeight());
    }

    private static FieldViolation refused(String field, String code, StockUnitChange change) {
        return new FieldViolation(field, code, change.product().getStockUnit().getName(), change.newUnit().getName(),
                change.product().getName());
    }

    /** 422 when nothing but the change of a stock unit is refused; empty when anything else is wrong as well. */
    static Optional<RuntimeException> refusal(List<FieldViolation> violations) {
        Set<String> codes = violations.stream().map(FieldViolation::code).collect(Collectors.toSet());
        return !REFUSALS.keySet().containsAll(codes) ? Optional.empty()
                : REFUSALS.entrySet().stream().filter(refusal -> codes.contains(refusal.getKey())).findFirst()
                        .map(refusal -> BusinessRuleException.onFields(refusal.getValue(), violations));
    }
}
