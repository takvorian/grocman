package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import de.tiktak.grocman.stock.domain.StockStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;

/** An entry in stock as the overview and the lists show it (W03.2, FM-S-6). */
public record StockedEntryResponse(StockEntryResponse entry,
        @Schema(description = "Of the product: FOOD or DISH.") ProductKind kind,
        @Schema(description = "What the due date means.") DueType dueType, LocationType locationType,
        @Schema(description = "Computed for today in the time zone of the installation: EXPIRED, EXPIRING "
                + "(never both), TO_CHILL, OPENED.") List<StockStatus> statuses,
        @Schema(description = "Past its use-by date: to be thrown away, not usable.") Boolean discard,
        @Schema(description = "What it is worth, rounded once to 4 places: entry.value if it has a price, else by the "
                + "last known price of the product, else 0.") BigDecimal stockValue,
        @Schema(description = "The actions maintained for the product and the present state of the entry; empty: its "
                + "state cannot be changed.") List<StateActionResponse> stateActions) {
}
