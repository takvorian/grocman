package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.ConversionContext;
import de.tiktak.grocman.masterdata.domain.ConversionContexts;
import de.tiktak.grocman.masterdata.domain.ConversionQuery;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.ProductBarcode;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.ReferencedUnits;
import de.tiktak.grocman.masterdata.domain.Resolution;
import de.tiktak.grocman.masterdata.domain.State;
import de.tiktak.grocman.masterdata.domain.Unit;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import de.tiktak.grocman.masterdata.domain.UnitService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Turns the lines of a withdrawal into the amounts taken from each entry (FM-BK-8, FM-BK-9): checks them, converts the
 * amounts (FM-U-5) and chooses the entries (FM-S-4). The preview shows the same plan. The number of queries depends
 * neither on the number of lines nor on that of the entries.
 */
@Component
class WithdrawalPlanner {

    private static final String ENTRY_FIELD = "stockEntryId";
    private static final String PRODUCT_FIELD = "productId";
    private static final String STATE_FIELD = "stateId";
    private static final String BARCODE_FIELD = "productBarcodeId";
    private static final String AMOUNT_FIELD = "amount";
    private static final String UNIT_FIELD = "unit";

    private final RecordReferences references;
    private final UnitService units;
    private final UnitConversionResolver resolver;

    WithdrawalPlanner(RecordReferences references, UnitService units, UnitConversionResolver resolver) {
        this.references = references;
        this.units = units;
        this.resolver = resolver;
    }

    /**
     * What a withdrawal decides on; locked when it is booked.
     *
     * @param products those the lines name, by id
     * @param entries those the lines name and the open ones of {@code products}
     */
    record Stock(Map<Long, Product> products, List<StockEntry> entries) {
    }

    /** @param choice what is left of the entries after all lines */
    record Plan(List<PlannedWithdrawal> lines, StockChoice choice) {
    }

    /** What the lines name, read together. */
    private record Named(Map<Long, StockEntry> entries, Map<Long, Product> products, Map<Long, State> states,
            ReferencedUnits units) {
    }

    /**
     * @param booking whether the plan is booked: then no amount may be missing
     * @param violations what the caller has found so far; all violations are reported together
     * @return a line may ask for more than there is: {@link PlannedWithdrawal#isShort}
     * @throws ValidationException 400 with every violated rule
     * @throws BusinessRuleException 422 {@code STOCK_ENTRY_CLOSED} on each closed entry named: the client has an old
     *     state before it, so nothing else is checked
     */
    Plan plan(List<WithdrawalDraft.Line> lines, Stock stock, boolean booking, List<FieldViolation> violations) {
        Named named = named(lines, stock);
        requireOpen(lines, named.entries());
        List<PlannedWithdrawal.Asked> asked = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            WithdrawalDraft.Line line = lines.get(index);
            String path = path(index);
            if (booking) {
                requireAmount(line, path, violations);
            }
            PlannedWithdrawal.Asked next = line.stockEntryId() == null ? ofProduct(line, path, named, violations)
                    : ofEntry(line, path, named, violations);
            if (next != null) {
                asked.add(next);
            }
        }
        List<@Nullable BigDecimal> requested = requested(asked, violations);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return chosen(asked, requested, new StockChoice(stock.entries()));
    }

    private static String path(int line) {
        return "lines[" + line + "].";
    }

    static Set<Long> ids(List<WithdrawalDraft.Line> lines, Function<WithdrawalDraft.Line, @Nullable Long> id) {
        return lines.stream().map(id).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    private Named named(List<WithdrawalDraft.Line> lines, Stock stock) {
        references.preload(stock.products().values(), new RecordReferences.Ids(Set.of(), Set.of(), Set.of(),
                ids(lines, WithdrawalDraft.Line::productBarcodeId)));
        return new Named(stock.entries().stream().collect(Collectors.toMap(StockEntry::getId, Function.identity())),
                stock.products(), references.findStates(ids(lines, WithdrawalDraft.Line::stateId)),
                units.findReferenced(lines.stream().map(WithdrawalDraft.Line::unit).filter(Objects::nonNull)
                        .toList()));
    }

    private static void requireOpen(List<WithdrawalDraft.Line> lines, Map<Long, StockEntry> entries) {
        List<FieldViolation> closed = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            StockEntry entry = entries.get(lines.get(index).stockEntryId());
            if (entry != null && entry.isClosed()) {
                closed.add(new FieldViolation(path(index) + ENTRY_FIELD, ErrorCodes.STOCK_ENTRY_CLOSED));
            }
        }
        if (!closed.isEmpty()) {
            throw BusinessRuleException.onFields(ErrorCodes.STOCK_ENTRY_CLOSED, closed);
        }
    }

    /** API-C-9: amount and unit belong together; only a whole entry needs neither. */
    private static void requireAmount(WithdrawalDraft.Line line, String path, List<FieldViolation> violations) {
        if (line.amount() == null && !(line.isWhole() && line.unit() == null)) {
            violations.add(new FieldViolation(path + AMOUNT_FIELD, ErrorCodes.FIELD_REQUIRED));
        }
    }

    // --- what a line names -------------------------------------------------------------------------------------

    /** Also of a product of which no stock is kept any more: what is left of it can still be used up. */
    private static PlannedWithdrawal.@Nullable Asked ofEntry(WithdrawalDraft.Line line, String path, Named named,
            List<FieldViolation> violations) {
        refuse(path + PRODUCT_FIELD, line.productId(), violations);
        refuse(path + STATE_FIELD, line.stateId(), violations);
        refuse(path + BARCODE_FIELD, line.productBarcodeId(), violations);
        StockEntry entry = named.entries().get(line.stockEntryId());
        if (entry == null) {
            violations.add(new FieldViolation(path + ENTRY_FIELD, ErrorCodes.FIELD_UNKNOWN_ID));
            return null;
        }
        return new PlannedWithdrawal.Asked(path, entry.getProduct(), entry, entry.getContent().state(),
                entry.getProductBarcodeId(), line.amount(), unit(line, path, entry.getProduct(), named, violations));
    }

    /** The entry named says it already. */
    private static void refuse(String field, @Nullable Long value, List<FieldViolation> violations) {
        if (value != null) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_INVALID));
        }
    }

    /** An inactive product and an inactive state are fine: what is in stock of them can be used up. */
    private PlannedWithdrawal.@Nullable Asked ofProduct(WithdrawalDraft.Line line, String path, Named named,
            List<FieldViolation> violations) {
        State state = named.states().get(line.stateId());
        if (line.stateId() != null && state == null) {
            violations.add(new FieldViolation(path + STATE_FIELD, ErrorCodes.FIELD_UNKNOWN_ID));
        }
        Product product = line.productId() == null ? null : named.products().get(line.productId());
        String refusal = null;
        if (line.productId() == null) {
            refusal = ErrorCodes.FIELD_REQUIRED;
        } else if (product == null) {
            refusal = ErrorCodes.FIELD_UNKNOWN_ID;
        } else if (!product.getBehaviour().stockTracked()) {
            refusal = ErrorCodes.FIELD_PRODUCT_NOT_STOCK_TRACKED; // FM-P-3
        }
        if (refusal != null) {
            violations.add(new FieldViolation(path + PRODUCT_FIELD, refusal));
            return null;
        }
        ProductBarcode barcode = references.barcode(path + BARCODE_FIELD, line.productBarcodeId(), product,
                violations);
        return new PlannedWithdrawal.Asked(path, product, null, state, barcode == null ? null : barcode.getId(),
                line.amount(), unit(line, path, product, named, violations));
    }

    private static @Nullable Unit unit(WithdrawalDraft.Line line, String path, Product product, Named named,
            List<FieldViolation> violations) {
        if (line.unit() != null) {
            return EnteredUnits.find(named.units(), path + UNIT_FIELD, line.unit(), product, violations);
        }
        if (line.amount() != null) {
            violations.add(new FieldViolation(path + UNIT_FIELD, ErrorCodes.FIELD_REQUIRED));
        }
        return null;
    }

    // --- amounts -----------------------------------------------------------------------------------------------

    /** FM-U-5: the amounts in the stock units, all with one reading of the conversions; one per line. */
    private List<@Nullable BigDecimal> requested(List<PlannedWithdrawal.Asked> asked,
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
                lines.stream().map(asked).map(WithdrawalPlanner::context).toList());
    }

    private static ConversionContext context(PlannedWithdrawal.Asked line) {
        return ConversionContexts.withBarcode(line.product(), line.barcodeId());
    }

    // --- entries -----------------------------------------------------------------------------------------------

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
}
