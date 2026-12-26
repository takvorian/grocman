package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.Shortage;
import de.tiktak.grocman.masterdata.domain.Unit;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * 422: lines ask for more than there is (FM-BK-8). Each has its own code in {@code errors},
 * {@code INSUFFICIENT_STOCK} for a product and {@code STOCK_AMOUNT_EXCEEDED} for an entry, and the available amount in
 * {@code shortages}; the code of the problem is that of the first.
 */
class WithdrawalRefusedException extends BusinessRuleException {

    private static final long serialVersionUID = 1L;

    private final transient List<FieldViolation> fieldViolations;
    private final transient List<Shortage> shortages = new ArrayList<>();

    /**
     * @param lines the lines that are short, at least one
     * @param availableAsEntered per line what is available in the unit it names
     */
    WithdrawalRefusedException(List<PlannedWithdrawal> lines, List<@Nullable BigDecimal> availableAsEntered) {
        super(lines.getFirst().shortageCode());
        fieldViolations = lines.stream().map(WithdrawalRefusedException::violation).toList();
        for (int index = 0; index < lines.size(); index++) {
            shortages.add(shortage(lines.get(index), availableAsEntered.get(index)));
        }
    }

    private static String field(PlannedWithdrawal line) {
        return line.asked().path() + "amount";
    }

    private static FieldViolation violation(PlannedWithdrawal line) {
        return new FieldViolation(field(line), line.shortageCode(), line.available().stripTrailingZeros(),
                line.asked().product().getStockUnit().getAbbreviation(), line.asked().product().getName());
    }

    private static Shortage shortage(PlannedWithdrawal line, @Nullable BigDecimal availableAsEntered) {
        Unit stockUnit = line.asked().product().getStockUnit();
        return new Shortage(field(line), quantity(line.requested(), stockUnit),
                quantity(line.available(), stockUnit),
                availableAsEntered == null ? null : quantity(availableAsEntered, line.asked().unit()));
    }

    private static Shortage.Quantity quantity(BigDecimal amount, Unit unit) {
        return new Shortage.Quantity(amount, unit.getId(), unit.getAbbreviation());
    }

    @Override
    public List<FieldViolation> getFieldViolations() {
        return fieldViolations;
    }

    @Override
    public List<Shortage> getShortages() {
        return List.copyOf(shortages);
    }
}
