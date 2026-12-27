package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.ConversionContexts;
import de.tiktak.grocman.masterdata.domain.ConversionQuery;
import de.tiktak.grocman.masterdata.domain.ReferencedUnits;
import de.tiktak.grocman.masterdata.domain.Resolution;
import de.tiktak.grocman.masterdata.domain.Unit;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import de.tiktak.grocman.masterdata.domain.UnitService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The amounts a request takes from stock entries, in the stock unit (FM-U-5). The package of the barcode an entry was
 * bought with counts for the conversion. The number of queries does not depend on the number of amounts.
 */
@Component
class EntryAmounts {

    private static final String AMOUNT_FIELD = "amount";
    private static final String UNIT_FIELD = "unit";

    private final UnitService units;
    private final UnitConversionResolver resolver;

    EntryAmounts(UnitService units, UnitConversionResolver resolver) {
        this.units = units;
        this.resolver = resolver;
    }

    /**
     * An amount as requested; without amount and unit everything there is.
     *
     * @param path what stands before the names of its fields, e.g. {@code lines[2].}
     */
    record Asked(String path, StockEntry entry, @Nullable BigDecimal amount, @Nullable String unit) {

        private boolean isEverything() {
            return amount == null && unit == null;
        }
    }

    /** @param entered {@code null}: everything there is */
    record Taken(BigDecimal stockAmount, @Nullable EnteredAmount entered) {

        /** A part that keeps its amount, with this content otherwise. */
        EntryDivision.Part toPart(EntryContent content) {
            return new EntryDivision.Part(stockAmount, entered, content.withAmount(stockAmount));
        }
    }

    /** An amount whose unit was found. */
    private record Entered(Asked asked, EnteredAmount amount) {
    }

    /**
     * The last check of a request: nothing is taken as long as anything is wrong with it.
     *
     * @param violations what the caller has found so far; all violations are reported together
     * @return one per amount asked for, in their order
     * @throws ValidationException 400 with every violated rule, here {@code REQUIRED}, {@code UNIT_UNKNOWN},
     *     {@code REFERENCE_INACTIVE}, {@code CONVERSION_NOT_FOUND}, {@code CONVERSION_OUT_OF_RANGE}
     * @throws BusinessRuleException 422 {@code STOCK_AMOUNT_EXCEEDED} on each amount that is no longer there
     */
    List<Taken> take(List<Asked> asked, List<FieldViolation> violations) {
        ReferencedUnits named = units.findReferenced(
                asked.stream().map(Asked::unit).filter(Objects::nonNull).toList());
        List<Entered> entered = asked.stream().filter(next -> !next.isEverything())
                .map(next -> entered(next, named, violations)).filter(Objects::nonNull).toList();
        Iterator<Taken> converted = converted(entered, violations).iterator();
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        List<Taken> taken = asked.stream().map(next -> next.isEverything()
                ? new Taken(next.entry().getContent().amount(), null) : converted.next()).toList();
        requireInStock(asked, taken);
        return taken;
    }

    /** API-C-9: amount and unit belong together. */
    private static @Nullable Entered entered(Asked asked, ReferencedUnits named, List<FieldViolation> violations) {
        if (asked.amount() == null || asked.unit() == null) {
            violations.add(new FieldViolation(asked.path() + (asked.amount() == null ? AMOUNT_FIELD : UNIT_FIELD),
                    ErrorCodes.FIELD_REQUIRED));
            return null;
        }
        Unit unit = EnteredUnits.find(named, asked.path() + UNIT_FIELD, asked.unit(), asked.entry().getProduct(),
                violations);
        return unit == null ? null : new Entered(asked, new EnteredAmount(asked.amount(), unit));
    }

    private List<Taken> converted(List<Entered> entered, List<FieldViolation> violations) {
        List<Resolution> resolutions = entered.isEmpty() ? Collections.emptyList() : resolver.tryResolveEach(
                entered.stream().map(next -> new ConversionQuery(next.amount().amount(),
                        next.amount().unit().getId(), next.asked().entry().getProduct().getStockUnit().getId()))
                        .toList(),
                entered.stream().map(next -> ConversionContexts.withBarcode(next.asked().entry().getProduct(),
                        next.asked().entry().getProductBarcodeId())).toList());
        List<Taken> taken = new ArrayList<>();
        for (int index = 0; index < entered.size(); index++) {
            Asked asked = entered.get(index).asked();
            taken.add(new Taken(EnteredUnits.stockAmount(resolutions.get(index), asked.path(),
                    asked.entry().getProduct(), violations), entered.get(index).amount()));
        }
        return taken;
    }

    /** FM-S-2: together the amounts take no more from an entry than it has. */
    private static void requireInStock(List<Asked> asked, List<Taken> taken) {
        Map<Long, BigDecimal> left = new HashMap<>();
        List<FieldViolation> exceeded = new ArrayList<>();
        for (int index = 0; index < asked.size(); index++) {
            StockEntry entry = asked.get(index).entry();
            BigDecimal rest = left.getOrDefault(entry.getId(), entry.getContent().amount())
                    .subtract(taken.get(index).stockAmount());
            left.put(entry.getId(), rest);
            if (rest.signum() < 0) {
                exceeded.add(new FieldViolation(asked.get(index).path() + AMOUNT_FIELD,
                        ErrorCodes.STOCK_AMOUNT_EXCEEDED));
            }
        }
        if (!exceeded.isEmpty()) {
            throw BusinessRuleException.onFields(ErrorCodes.STOCK_AMOUNT_EXCEEDED, exceeded);
        }
    }
}
