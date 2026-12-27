package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.stock.domain.StockOverviewService;
import de.tiktak.grocman.stock.domain.StockStatusService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** What is in the house: the overview, the lists and the counters built on the status of the stock (FM-S-3). */
@RestController
@RequestMapping(StockOverviewController.PATH)
@Tag(name = "stock-overview")
public class StockOverviewController {

    static final String PATH = "/api/v1/stock";
    /** Longest look ahead of the list of expiring stock: a hundred years. */
    static final int MAX_DAYS = 36_500;
    private static final String PRODUCT = "product";
    private static final String LOCATION = "location";
    private static final String DUE_DATE = "dueDate";
    private static final String NULLS_LAST = " Rows without a value of the sort property come last.";

    private final StockOverviewService overview;
    private final StockStatusService status;
    private final StockOverviewMapper mapper;

    public StockOverviewController(StockOverviewService overview, StockStatusService status,
            StockOverviewMapper mapper) {
        this.overview = overview;
        this.status = status;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission(Permission.STOCK_READ)
    @Operation(operationId = "getStockOverview", summary = "Stock overview",
            description = "What is in stock, per product or per entry, with sums and counters. Without sort parameter "
                    + "by the name of the product, and the entries of one product by due date. "
                    + "A product with several entries is sorted by the first of its locations, its earliest dates "
                    + "and the sums of its entries; id is that of the product."
                    + NULLS_LAST)
    @SortableFields({PRODUCT, "productGroup", LOCATION, "amount", DUE_DATE, "chillFrom", "value", "id"})
    public StockOverviewResponse overview(@ParameterObject PageQuery query,
            @Valid @ParameterObject StockOverviewParameters filter,
            @Parameter(description = "true: one row per product with its entries; false: one row per entry, and one "
                    + "without entry for a product without stock.")
            @RequestParam(defaultValue = "true") boolean grouped) {
        return mapper.toResponse(overview.overview(filter.toFilter(), grouped, pageable(query, PRODUCT)));
    }

    @GetMapping("/expiring")
    @RequiresPermission(Permission.STOCK_READ)
    @Operation(operationId = "listExpiringStock", summary = "Expired and expiring stock entries",
            description = "Without sort parameter by due date." + NULLS_LAST)
    @SortableFields({DUE_DATE, PRODUCT, LOCATION})
    public PageResponse<StockedEntryResponse> expiring(@ParameterObject PageQuery query,
            @Parameter(description = "Entries whose due date is at most this many days ahead, for this answer also "
                    + "their status EXPIRING. Absent: the lead times of the settings, which differ for best-before "
                    + "and use-by dates.")
            @RequestParam(required = false) @Min(0) @Max(MAX_DAYS) @Nullable Integer days) {
        return PageResponse.of(status.expiring(days, pageable(query, DUE_DATE, PRODUCT)), mapper::toResponse);
    }

    @GetMapping("/leftovers")
    @RequiresPermission(Permission.STOCK_READ)
    @Operation(operationId = "listLeftovers", summary = "Stock entries in cooled locations, to be used up",
            description = "Entries with discard=true are past their use-by date: throw them away, never plan with "
                    + "them. Without sort parameter by due date." + NULLS_LAST)
    @SortableFields({DUE_DATE, PRODUCT, LOCATION})
    public PageResponse<StockedEntryResponse> leftovers(@ParameterObject PageQuery query) {
        return PageResponse.of(status.leftovers(pageable(query, DUE_DATE, PRODUCT)), mapper::toResponse);
    }

    @GetMapping("/summary")
    @RequiresPermission(Permission.STOCK_READ)
    @Operation(operationId = "getStockSummary", summary = "Counters of the start page about the stock",
            description = "The same numbers as statusCounts of the overview without filter.")
    public StockSummaryResponse summary() {
        return mapper.toResponse(status.summary());
    }

    private static Pageable pageable(PageQuery query, String... defaultSort) {
        return Paging.toPageable(query.sort() == null || query.sort().isEmpty()
                ? new PageQuery(query.page(), query.size(), List.of(defaultSort)) : query);
    }
}
