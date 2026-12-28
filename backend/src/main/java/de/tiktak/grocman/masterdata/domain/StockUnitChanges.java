package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Products that get another stock unit (FM-U-6). A product with stock or bookings can only get one its present unit
 * converts into; its stock follows ({@link StockUnitFollower}), its bookings keep their unit. Amounts of the product
 * that are in the stock unit are converted unless the request names them ({@link NamedAmounts}).
 */
@Component
class StockUnitChanges {

    static final String QUICK_CONSUME_FIELD = "quickConsumeAmount";
    private static final Set<String> REFUSALS = Set.of(ErrorCodes.STOCK_UNIT_NOT_CONVERTIBLE,
            ErrorCodes.STOCK_UNIT_OUT_OF_RANGE);

    private final UnitRepository units;
    private final RecordUses uses;
    private final UnitConversionResolver resolver;
    private final StockUnitFollower stock;

    StockUnitChanges(UnitRepository units, RecordUses uses, UnitConversionResolver resolver,
            StockUnitFollower stock) {
        this.units = units;
        this.uses = uses;
        this.resolver = resolver;
        this.stock = stock;
    }

    /**
     * What becomes of the stock of these products, for those that have any or had some.
     *
     * @param changes at most one per product
     */
    Map<Long, Outcome> outcomes(List<StockUnitChange> changes) {
        Map<Long, UseCounts> counts = uses.count(RecordKind.PRODUCT, changes.stream()
                .map(change -> change.product().getId()).toList());
        List<StockUnitChange> booked = changes.stream()
                .filter(change -> hasStock(counts.get(change.product().getId()))).toList();
        if (booked.isEmpty()) {
            return Map.of();
        }
        List<ConvertedStock> converted = stock.convert(booked);
        return IntStream.range(0, booked.size()).mapToObj(index -> new Outcome(booked.get(index), converted.get(index)))
                .collect(Collectors.toMap(outcome -> outcome.change().product().getId(), Function.identity()));
    }

    private static boolean hasStock(@Nullable UseCounts counts) {
        return counts != null
                && counts.of(RecordUse.PRODUCT_STOCK_ENTRIES) + counts.of(RecordUse.PRODUCT_BOOKINGS) > 0;
    }

    /** What becomes of the stock of one product. */
    record Outcome(StockUnitChange change, ConvertedStock stock) {

        Optional<FieldViolation> violation() {
            return Optional.ofNullable(stock.refusal())
                    .map(code -> refused(ProductReferenceFinder.STOCK_UNIT_FIELD, code, change));
        }
    }

    /** The changes of the stock unit among these, for units that exist; another one is refused elsewhere. */
    List<StockUnitChange> of(List<ProductRules.Subject> subjects) {
        List<ProductRules.Subject> changing = subjects.stream().filter(ProductRules.Subject::changesStockUnit)
                .toList();
        if (changing.isEmpty()) {
            return List.of();
        }
        Map<Long, Unit> named = units.findAllById(changing.stream()
                        .map(subject -> subject.draft().links().stockUnitId()).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Unit::getId, Function.identity()));
        return changing.stream().filter(subject -> named.containsKey(subject.draft().links().stockUnitId()))
                .map(subject -> new StockUnitChange(subject.current(),
                        named.get(subject.draft().links().stockUnitId()))).toList();
    }

    /** One amount of a product that follows its stock unit. */
    private record Following(int row, String field, BigDecimal amount, StockUnitChange change) {

        private ConversionQuery query() {
            return new ConversionQuery(amount, change.product().getStockUnit().getId(), change.newUnit().getId());
        }
    }

    /**
     * The rows with the amounts that follow the stock unit converted. Without a conversion they stay as they are: a
     * product with stock is then refused anyway, and nobody knows them for another one.
     *
     * @param violations gets {@code STOCK_UNIT_OUT_OF_RANGE} on an amount that cannot be stored in the new unit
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
                case Resolution.NoPath _ -> { }
            }
        }
        return rows.stream().map(row -> row.withDraft(row.draft().withAmounts(amounts.get(row.index())))).toList();
    }

    private List<Following> following(List<ProductBatch.Row> rows) {
        Map<Long, StockUnitChange> changes = of(rows.stream().map(ProductBatch.Row::subject).toList()).stream()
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

    /** 422 when nothing but the conversion of the stock is refused; empty when anything else is wrong as well. */
    static Optional<RuntimeException> refusal(List<FieldViolation> violations) {
        Set<String> codes = violations.stream().map(FieldViolation::code).collect(Collectors.toSet());
        return codes.isEmpty() || !REFUSALS.containsAll(codes) ? Optional.empty()
                : Optional.of(BusinessRuleException.onFields(codes.contains(ErrorCodes.STOCK_UNIT_NOT_CONVERTIBLE)
                        ? ErrorCodes.STOCK_UNIT_NOT_CONVERTIBLE : ErrorCodes.STOCK_UNIT_OUT_OF_RANGE, violations));
    }
}
