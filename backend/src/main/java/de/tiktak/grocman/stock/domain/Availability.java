package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.api.UnitAmount;
import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.masterdata.domain.Unit;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * What a line asks for and what is there (FM-BK-8): the one source of the shortages of every refusal and of the preview
 * of a withdrawal, so that all say the same.
 *
 * @param requested in the stock unit; {@code null} in a preview without an amount
 * @param available in the stock unit
 * @param availableAsEntered in the unit of the line, for display
 * @param missing {@code null}: the stock suffices
 * @param inOtherStates stock of the product the line does not take from because of its state; {@code null}: none
 */
public record Availability(@Nullable UnitAmount requested, UnitAmount available,
        @Nullable UnitAmount availableAsEntered, @Nullable UnitAmount missing, @Nullable UnitAmount inOtherStates) {

    /** @param choice what is left after all lines */
    static Availability of(PlannedWithdrawal line, @Nullable BigDecimal availableAsEntered, StockChoice choice) {
        Unit stockUnit = line.asked().product().getStockUnit();
        BigDecimal others = choice.available(line.asked()::isInAnotherState);
        return new Availability(amount(line.requested(), stockUnit),
                new UnitAmount(line.available(), toRef(stockUnit)), amount(availableAsEntered, line.asked().unit()),
                line.isShort() ? amount(line.missing(), stockUnit) : null,
                others.signum() > 0 ? amount(others, stockUnit) : null);
    }

    private static @Nullable UnitAmount amount(@Nullable BigDecimal amount, @Nullable Unit unit) {
        return amount == null || unit == null ? null : new UnitAmount(amount, toRef(unit));
    }

    private static UnitRef toRef(Unit unit) {
        return new UnitRef(unit.getId(), unit.getName(), unit.getNamePlural(), unit.getAbbreviation(),
                unit.getDecimals(), unit.getKind());
    }
}
