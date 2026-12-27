package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.ProductBarcode;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.ReferencedUnits;
import de.tiktak.grocman.masterdata.domain.State;
import java.util.ArrayList;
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
 * Turns the lines of a withdrawal into the amounts taken from each entry (FM-BK-8, FM-BK-9): checks what they name and
 * leaves the amounts to {@link RequestedAmounts}. The preview shows the same plan. The number of queries depends
 * neither on the number of lines nor on that of the entries.
 */
@Component
class WithdrawalPlanner {

    private static final String PRODUCT_FIELD = "productId";
    private static final String STATE_FIELD = "stateId";
    private static final String BARCODE_FIELD = "productBarcodeId";

    private final RecordReferences references;
    private final RequestedAmounts amounts;

    WithdrawalPlanner(RecordReferences references, RequestedAmounts amounts) {
        this.references = references;
        this.amounts = amounts;
    }

    /**
     * What a withdrawal decides on; locked when it is booked.
     *
     * @param products those the lines name, by id
     * @param entries those the lines name and the open ones of {@code products}
     */
    record Stock(Map<Long, Product> products, List<StockEntry> entries) {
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
    RequestedAmounts.Plan plan(List<WithdrawalDraft.Line> lines, Stock stock, boolean booking,
            List<FieldViolation> violations) {
        Named named = named(lines, stock);
        EntryBookings.requireInStock(entriesNamed(lines), named.entries());
        List<PlannedWithdrawal.Asked> asked = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            WithdrawalDraft.Line line = lines.get(index);
            String path = path(index);
            if (booking) {
                RequestedAmounts.requireAmount(path, line.stockEntryId() != null, line.amount(), line.unit(),
                        violations);
            }
            PlannedWithdrawal.Asked next = line.stockEntryId() == null ? ofProduct(line, path, named, violations)
                    : ofEntry(line, path, named, violations);
            if (next != null) {
                asked.add(next);
            }
        }
        return amounts.plan(asked, stock.entries(), violations);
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
                amounts.findUnits(lines.stream().map(WithdrawalDraft.Line::unit)));
    }

    private static List<EntryBookings.Named> entriesNamed(List<WithdrawalDraft.Line> lines) {
        return IntStream.range(0, lines.size()).filter(index -> lines.get(index).stockEntryId() != null)
                .mapToObj(index -> new EntryBookings.Named(path(index), lines.get(index).stockEntryId())).toList();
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
            violations.add(new FieldViolation(path + EntryBookings.ENTRY_FIELD, ErrorCodes.FIELD_UNKNOWN_ID));
            return null;
        }
        return RequestedAmounts.ofEntry(path, entry, line.amount(), line.unit(), named.units(), violations);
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
                line.amount(), RequestedAmounts.unit(path, line.amount(), line.unit(), product, named.units(),
                        violations));
    }
}
