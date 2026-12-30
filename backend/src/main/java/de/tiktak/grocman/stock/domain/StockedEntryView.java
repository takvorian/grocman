package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import de.tiktak.grocman.masterdata.domain.StateAction;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/**
 * An entry in stock with everything the overview and the lists say about it.
 *
 * @param statuses those of the entry (FM-S-3)
 * @param kind of the product
 * @param discard past its use-by date: to be thrown away, never to be offered as usable (FM-S-6, FM-SH-6)
 * @param stockValue what it is worth, without a price of its own by the last price of the product (FM-S-7);
 *     rounded once
 * @param stateActions what is maintained for its product and state (FM-ST-3)
 */
public record StockedEntryView(StockEntryView entry, ProductKind kind, DueType dueType, LocationType locationType,
        Set<StockStatus> statuses, boolean discard, BigDecimal stockValue, List<StateAction> stateActions) {
}
