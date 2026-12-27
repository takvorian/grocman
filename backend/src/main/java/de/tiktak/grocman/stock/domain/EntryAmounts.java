package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.ReferencedUnits;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The amounts a request takes from entries it names, for the booking types that divide an entry (FM-BK-10, FM-BK-11,
 * FM-BK-13). They are read, converted and checked by {@link RequestedAmounts}, as those of a withdrawal are.
 */
@Component
class EntryAmounts {

    private final RequestedAmounts amounts;

    EntryAmounts(RequestedAmounts amounts) {
        this.amounts = amounts;
    }

    /**
     * An amount as requested; without amount and unit everything there is.
     *
     * @param path what stands before the names of its fields, e.g. {@code lines[2].}
     */
    record Asked(String path, StockEntry entry, @Nullable BigDecimal amount, @Nullable String unit) {
    }

    /** @param entered {@code null}: everything there is */
    record Taken(BigDecimal stockAmount, @Nullable EnteredAmount entered) {

        private static Taken of(PlannedWithdrawal line) {
            PlannedWithdrawal.Asked asked = line.asked();
            return new Taken(line.requested(),
                    asked.isConvertible() ? new EnteredAmount(asked.amount(), asked.unit()) : null);
        }

        /** A part that keeps its amount, with this content otherwise. */
        EntryDivision.Part toPart(EntryContent content) {
            return new EntryDivision.Part(stockAmount, entered, content.withAmount(stockAmount));
        }
    }

    /**
     * The last check of a request: nothing is taken as long as anything is wrong with it.
     *
     * @param violations what the caller has found so far; all violations are reported together
     * @return one per amount asked for, in their order
     * @throws ValidationException 400 with every violated rule, here {@code REQUIRED}, {@code UNIT_UNKNOWN},
     *     {@code REFERENCE_INACTIVE}, {@code CONVERSION_NOT_FOUND}, {@code CONVERSION_OUT_OF_RANGE}
     * @throws StockShortageException 422 {@code STOCK_AMOUNT_EXCEEDED} on each amount that is no longer there
     */
    List<Taken> take(List<Asked> asked, List<FieldViolation> violations) {
        ReferencedUnits named = amounts.findUnits(asked.stream().map(Asked::unit));
        List<PlannedWithdrawal.Asked> lines = new ArrayList<>();
        for (Asked next : asked) {
            RequestedAmounts.requireAmount(next.path(), true, next.amount(), next.unit(), violations);
            lines.add(RequestedAmounts.ofEntry(next.path(), next.entry(), next.amount(), next.unit(), named,
                    violations));
        }
        RequestedAmounts.Plan plan = amounts.plan(lines,
                asked.stream().map(Asked::entry).collect(Collectors.toSet()), violations);
        amounts.requireInStock(plan);
        return plan.lines().stream().map(Taken::of).toList();
    }
}
