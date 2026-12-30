package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.Shortage;
import java.util.ArrayList;
import java.util.List;

/**
 * 422: lines ask for more than there is (FM-BK-8, FM-S-2). Each is named in {@code errors} and, with the
 * available amount, in {@code shortages}, however many there are; the code of the problem is that of the first,
 * {@code INSUFFICIENT_STOCK} for a product and {@code STOCK_AMOUNT_EXCEEDED} for an entry.
 */
class StockShortageException extends BusinessRuleException {

    private static final long serialVersionUID = 1L;

    private final transient List<FieldViolation> fieldViolations;
    private final transient List<Shortage> shortages;

    /**
     * @param lines the lines that are short, at least one
     * @param availabilities what is there, one per line
     */
    StockShortageException(List<PlannedWithdrawal> lines, List<Availability> availabilities) {
        super(lines.getFirst().shortageCode());
        fieldViolations = lines.stream().map(PlannedWithdrawal::shortage).toList();
        List<Shortage> named = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            Availability there = availabilities.get(index);
            named.add(new Shortage(lines.get(index).amountField(), there.requested(), there.available(),
                    there.availableAsEntered(), there.missing(), there.inOtherStates()));
        }
        shortages = List.copyOf(named);
    }

    @Override
    public List<FieldViolation> getFieldViolations() {
        return fieldViolations;
    }

    @Override
    public List<Shortage> getShortages() {
        return shortages;
    }
}
