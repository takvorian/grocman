package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.ConversionContexts;
import de.tiktak.grocman.masterdata.domain.ConversionQuery;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.ReferencedUnits;
import de.tiktak.grocman.masterdata.domain.Resolution;
import de.tiktak.grocman.masterdata.domain.Unit;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import de.tiktak.grocman.masterdata.domain.UnitService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The amounts a request takes out of the stock, for every booking type that does (FM-BK-8 to FM-BK-13): reads amount
 * and unit of each line, converts them (FM-U-5), shares the stock among the lines (FM-S-4) and says what is not there.
 * The number of queries depends neither on the number of lines nor on that of the entries.
 */
@Component
class RequestedAmounts {

    private static final String AMOUNT_FIELD = "amount";
    private static final String UNIT_FIELD = "unit";

    private final UnitService units;
    private final UnitConversionResolver resolver;

    RequestedAmounts(UnitService units, UnitConversionResolver resolver) {
        this.units = units;
        this.resolver = resolver;
    }

    /** @param choice what is left of the entries after all lines */
    record Plan(List<PlannedWithdrawal> lines, StockChoice choice) {
    }

    // --- amount and unit of a line ------------------------------------------------------------------------------

    /** The units of all lines, read together. */
    ReferencedUnits findUnits(Stream<@Nullable String> named) {
        return units.findReferenced(named.filter(Objects::nonNull).toList());
    }

    /**
     * API-C-9: amount and unit belong together; a line that names an entry needs neither, it then means all of it.
     *
     * @param path what stands before the names of its fields, e.g. {@code lines[2].}
     */
    static void requireAmount(String path, boolean entryNamed, @Nullable BigDecimal amount, @Nullable String unit,
            List<FieldViolation> violations) {
        if (amount == null && !(entryNamed && unit == null)) {
            violations.add(new FieldViolation(path + AMOUNT_FIELD, ErrorCodes.FIELD_REQUIRED));
        }
    }

    /** The unit a line names; {@code null} without one. */
    static @Nullable Unit unit(String path, @Nullable BigDecimal amount, @Nullable String unit, Product product,
            ReferencedUnits named, List<FieldViolation> violations) {
        if (unit != null) {
            return EnteredUnits.find(named, path + UNIT_FIELD, unit, product, violations);
        }
        if (amount != null) {
            violations.add(new FieldViolation(path + UNIT_FIELD, ErrorCodes.FIELD_REQUIRED));
        }
        return null;
    }

    /** A line that takes from this entry only. */
    static PlannedWithdrawal.Asked ofEntry(String path, StockEntry entry, @Nullable BigDecimal amount,
            @Nullable String unit, ReferencedUnits named, List<FieldViolation> violations) {
        return new PlannedWithdrawal.Asked(path, entry.getProduct(), entry, entry.getContent().state(),
                entry.getProductBarcodeId(), amount,
                unit(path, amount, unit, entry.getProduct(), named, violations));
    }

    // --- planning -----------------------------------------------------------------------------------------------

    /**
     * The last check of the values of a request: nothing is planned as long as anything is wrong with them.
     *
     * @param stock the entries the lines may take from, each once
     * @param violations what the caller has found so far; all violations are reported together
     * @return one line per amount asked for, in their order; it may ask for more than there is, see
     *     {@link #requireInStock}
     * @throws ValidationException 400 with every violated rule, here {@code CONVERSION_NOT_FOUND} and
     *     {@code CONVERSION_OUT_OF_RANGE}
     */
    Plan plan(List<PlannedWithdrawal.Asked> asked, Collection<StockEntry> stock, List<FieldViolation> violations) {
        List<@Nullable BigDecimal> requested = inStockUnits(asked, violations);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return chosen(asked, requested, new StockChoice(stock));
    }

    /**
     * FM-U-5: the amounts in the stock units, all with one reading of the conversions; one per line. Only usable when
     * nothing was added to {@code violations}.
     */
    List<@Nullable BigDecimal> inStockUnits(List<PlannedWithdrawal.Asked> asked,
            List<FieldViolation> violations) {
        Iterator<Resolution> resolutions = resolve(asked.stream().filter(PlannedWithdrawal.Asked::isConvertible)
                .toList(), Function.identity(), line -> new ConversionQuery(line.amount(), line.unit().getId(),
                        line.product().getStockUnit().getId())).iterator();
        List<@Nullable BigDecimal> requested = new ArrayList<>();
        for (PlannedWithdrawal.Asked line : asked) {
            if (line.isConvertible()) {
                requested.add(EnteredUnits.stockAmount(resolutions.next(), line.path(), line.product(), violations));
            } else {
                requested.add(line.entry() == null ? null : line.entry().getContent().amount());
            }
        }
        return requested;
    }

    private static Plan chosen(List<PlannedWithdrawal.Asked> asked, List<@Nullable BigDecimal> requested,
            StockChoice choice) {
        Map<Integer, PlannedWithdrawal> planned = new HashMap<>();
        for (boolean entryNamed : new boolean[] {true, false}) { // a line that names its entry has no other choice
            for (int index = 0; index < asked.size(); index++) {
                PlannedWithdrawal.Asked line = asked.get(index);
                if (entryNamed == (line.entry() != null)) {
                    BigDecimal amount = requested.get(index);
                    planned.put(index, new PlannedWithdrawal(line, amount, choice.available(line::mayTakeFrom),
                            choice.take(line::mayTakeFrom, amount == null ? BigDecimal.ZERO : amount)));
                }
            }
        }
        return new Plan(IntStream.range(0, asked.size()).mapToObj(planned::get).toList(), choice);
    }

    // --- what is there ------------------------------------------------------------------------------------------

    /**
     * FM-S-2: together the lines take no more than there is.
     *
     * @throws StockShortageException naming each amount that is not there
     */
    void requireInStock(Plan plan) {
        List<PlannedWithdrawal> missing = plan.lines().stream().filter(PlannedWithdrawal::isShort).toList();
        if (!missing.isEmpty()) {
            throw new StockShortageException(missing, availabilities(missing, plan.choice()));
        }
    }

    /**
     * What is there for each of the lines.
     *
     * @param choice what is left after all lines of the request
     */
    List<Availability> availabilities(List<PlannedWithdrawal> lines, StockChoice choice) {
        Iterator<@Nullable BigDecimal> asEntered = availableAsEntered(lines).iterator();
        return lines.stream().map(line -> Availability.of(line, asEntered.next(), choice)).toList();
    }

    /** One per line; {@code null} without a unit or where the amount cannot be shown in it. */
    private List<@Nullable BigDecimal> availableAsEntered(List<PlannedWithdrawal> lines) {
        Iterator<Resolution> resolutions = resolve(lines.stream().filter(line -> line.asked().unit() != null).toList(),
                PlannedWithdrawal::asked, line -> new ConversionQuery(line.available(),
                        line.asked().product().getStockUnit().getId(), line.asked().unit().getId())).iterator();
        return lines.stream().map(line -> line.asked().unit() != null
                && resolutions.next() instanceof Resolution.Resolved resolved ? resolved.result().result() : null)
                .toList();
    }

    private <T> List<Resolution> resolve(List<T> lines, Function<T, PlannedWithdrawal.Asked> asked,
            Function<T, ConversionQuery> query) {
        return lines.isEmpty() ? List.of() : resolver.tryResolveEach(lines.stream().map(query).toList(),
                lines.stream().map(asked).map(line -> ConversionContexts.withBarcode(line.product(),
                        line.barcodeId())).toList());
    }
}
