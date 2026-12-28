package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.stock.domain.StockEntryDetails;
import de.tiktak.grocman.stock.domain.StockEntryFilter;
import de.tiktak.grocman.stock.domain.StockQueries;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stock entries (FM-S). Their amounts, dates and places change only through bookings. */
@RestController
@RequestMapping(StockEntryController.PATH)
@Tag(name = "stock-entries")
public class StockEntryController {

    static final String PATH = "/api/v1/stock-entries";
    private static final String DUE_DATE = "dueDate";

    private final StockQueries queries;
    private final StockEntryDetails details;
    private final StockMapper mapper;

    public StockEntryController(StockQueries queries, StockEntryDetails details, StockMapper mapper) {
        this.queries = queries;
        this.details = details;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission(Permission.STOCK_READ)
    @Operation(operationId = "listStockEntries", summary = "Stock entries",
            description = "Without sort parameter by due date. Entries without a value of the sort property come last, "
                    + "such as those that never expire.")
    @SortableFields({"product", "location", "state", "amount", DUE_DATE, "chillFrom", "purchasedOn", "createdAt",
        "closedAt", "containerType", "tareWeight", "opened", "id"})
    public PageResponse<StockEntryResponse> list(@ParameterObject PageQuery query,
            @RequestParam(required = false) @Nullable Long productId,
            @RequestParam(required = false) @Nullable Long locationId,
            @RequestParam(required = false) @Nullable Long stateId,
            @Parameter(description = "Only entries in a container of this type.")
            @RequestParam(required = false) @Nullable Long containerTypeId,
            @Parameter(description = "Only entries that are (true) or are not (false) opened.")
            @RequestParam(required = false) @Nullable Boolean opened,
            @Parameter(description = "First due date, inclusive. With it or dueTo, entries without due date are left "
                    + "out.")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate dueFrom,
            @Parameter(description = "Last due date, inclusive; 400 PERIOD_REVERSED when it lies before dueFrom.")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate dueTo,
            @Parameter(description = "true: entries in stock; false: closed ones, whose amount is 0. Not to be "
                    + "confused with opened.")
            @RequestParam(defaultValue = "true") boolean open) {
        PageQuery sorted = query.sort() == null || query.sort().isEmpty()
                ? new PageQuery(query.page(), query.size(), List.of(DUE_DATE)) : query;
        return PageResponse.of(queries.entries(new StockEntryFilter(productId, locationId, stateId, containerTypeId,
                opened, dueFrom, dueTo, open), Paging.toPageable(sorted)), mapper::toResponse);
    }

    @GetMapping("/{id}")
    @RequiresPermission(Permission.STOCK_READ)
    @Operation(operationId = "getStockEntry", summary = "One stock entry, in stock or closed")
    public StockEntryResponse get(@PathVariable long id) {
        return mapper.toResponse(queries.entry(id));
    }

    @PatchMapping("/{id}")
    @RequiresPermission(Permission.STOCK_BOOK)
    @Operation(operationId = "patchStockEntry", summary = "Change note, container type or tare of a stock entry",
            description = "Everything else changes only through bookings. Absent = unchanged, null = cleared. 400 "
                    + "UNKNOWN_ID, REFERENCE_INACTIVE on containerTypeId." + StockApi.CONFLICT_RULE)
    public StockEntryResponse patch(@PathVariable long id, @Valid @RequestBody StockEntryPatchRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(details.change(id, version, mapper.toChanges(request)));
    }
}
