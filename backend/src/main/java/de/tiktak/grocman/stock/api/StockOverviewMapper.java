package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.masterdata.domain.StateAction;
import de.tiktak.grocman.stock.domain.MinimumStock;
import de.tiktak.grocman.stock.domain.StockOverview;
import de.tiktak.grocman.stock.domain.StockOverviewRow;
import de.tiktak.grocman.stock.domain.StockSummary;
import de.tiktak.grocman.stock.domain.StockedEntryView;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps the stock overview and the lists beside it. */
@Component
public class StockOverviewMapper {

    private final StockMapper stock;

    public StockOverviewMapper(StockMapper stock) {
        this.stock = stock;
    }

    public StockOverviewResponse toResponse(StockOverview overview) {
        PageResponse<StockOverviewRowResponse> page = PageResponse.of(overview.rows(), this::toResponse);
        return new StockOverviewResponse(page.content(), page.page(), page.size(), page.totalElements(),
                new StockOverviewResponse.TotalsResponse(overview.products(), overview.entries(), overview.value(),
                        overview.entriesAtLastPrice(), overview.entriesWithoutPrice()),
                overview.counts().entrySet().stream().map(count -> new StockOverviewResponse.StatusCountResponse(
                        count.getKey(), count.getValue())).toList());
    }

    private StockOverviewRowResponse toResponse(StockOverviewRow row) {
        return new StockOverviewRowResponse(StockMapper.toRef(row.product()), row.kind(),
                StockMapper.toRef(row.productGroup()),
                row.tags().stream().map(StockMapper::toRef).toList(), row.active(), row.stockTracked(),
                List.copyOf(row.statuses()), StockMapper.toResponse(row.amount()),
                row.amountsByState().stream().map(amount -> new StockOverviewRowResponse.StateAmountResponse(
                        StockMapper.toRef(amount.state()), StockMapper.toResponse(amount.amount()))).toList(),
                StockMapper.toResponse(row.totalAmount()), toResponse(row.minimum()), row.dueDate(),
                row.chillFrom(), row.value(), row.entries().stream().map(this::toResponse).toList());
    }

    private static @Nullable MinimumStockResponse toResponse(@Nullable MinimumStock minimum) {
        return minimum == null ? null : new MinimumStockResponse(minimum.amount(), minimum.available(),
                minimum.missing(), minimum.incomplete());
    }

    public StockedEntryResponse toResponse(StockedEntryView entry) {
        return new StockedEntryResponse(stock.toResponse(entry.entry()), entry.kind(), entry.dueType(),
                entry.locationType(),
                List.copyOf(entry.statuses()), entry.discard(), entry.stockValue(),
                entry.stateActions().stream().map(StockOverviewMapper::toResponse).toList());
    }

    private static StateActionResponse toResponse(StateAction action) {
        return new StateActionResponse(action.actionId(), action.name(), action.icon());
    }

    public StockSummaryResponse toResponse(StockSummary summary) {
        return new StockSummaryResponse(summary.expired(), summary.expiring(), summary.toChill(),
                summary.belowMinimum());
    }
}
