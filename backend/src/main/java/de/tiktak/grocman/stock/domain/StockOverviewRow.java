package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A row of the overview (W03.2): a product and those of its entries that match the filter; one of them when it is not
 * grouped; none when there is nothing of the product (W03.5).
 *
 * @param statuses those of the product and of the entries shown
 * @param amount of the entries shown, in all states
 * @param amountsByState the same amount by state, fresh first (FM-ST-5)
 * @param totalAmount of everything there is of the product, whatever the filter
 * @param minimum of the product as a whole; {@code null}: it has no minimum stock
 * @param dueDate the earliest of the entries shown
 * @param chillFrom the earliest of the entries shown that are not cooled
 * @param value of the entries shown (FM-S-7), rounded once
 */
public record StockOverviewRow(RecordRef product, ProductKind kind, @Nullable RecordRef productGroup, List<KeyTag> tags,
        boolean active, boolean stockTracked, Set<StockStatus> statuses, StockAmount amount,
        List<StateAmount> amountsByState, StockAmount totalAmount, @Nullable MinimumStock minimum,
        @Nullable LocalDate dueDate, @Nullable LocalDate chillFrom, BigDecimal value,
        List<StockedEntryView> entries) {

    /** @param state {@code null}: fresh */
    public record StateAmount(@Nullable StateView state, StockAmount amount) {
    }
}
