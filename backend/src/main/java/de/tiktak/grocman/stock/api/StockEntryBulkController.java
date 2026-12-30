package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.stock.domain.BookingAnswer;
import de.tiktak.grocman.stock.domain.BookingRequests;
import de.tiktak.grocman.stock.domain.StockEntryBulkService;
import de.tiktak.grocman.stock.domain.StockEntryEdits;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The table of stock entries that are edited together (W06.6). */
@RestController
@RequestMapping(StockEntryController.PATH)
@Tag(name = "stock-entries")
public class StockEntryBulkController {

    private static final String OPERATION = "PATCH " + StockEntryController.PATH;

    private final StockEntryBulkService bulk;
    private final BookingRequests requests;
    private final BookingSources sources;
    private final StockEntryEditsMapper mapper;

    public StockEntryBulkController(StockEntryBulkService bulk, BookingRequests requests, BookingSources sources,
            StockEntryEditsMapper mapper) {
        this.bulk = bulk;
        this.requests = requests;
        this.sources = sources;
        this.mapper = mapper;
    }

    @PatchMapping
    @RequiresPermission(Permission.STOCK_BOOK)
    @Operation(operationId = "patchStockEntries", summary = "Change up to " + StockEntryBulkService.MAX_ENTRIES
            + " stock entries together, all or nothing",
            description = "Absent = unchanged, null = cleared. New locations are booked as one TRANSFER, dates that "
                    + "are set right as one INVENTORY transaction after it; note, container type and tare are no "
                    + "booking (as in patchStockEntry). An entry with a new location and a due date has the due date "
                    + "in the transfer; it is corrected besides only when its due date is cleared or chillFrom is not "
                    + "what the transfer makes of it. 422 STOCK_ENTRY_CLOSED on entries[i].stockEntryId, then 409 "
                    + "CONCURRENT_MODIFICATION on entries[i].version when an entry is not as the user has seen it, "
                    + "then 400 with every other violated rule on entries[i].…: UNKNOWN_ID, DUPLICATE, "
                    + "REFERENCE_INACTIVE, SAME_LOCATION, NEVER_EXPIRES, NOTHING_CHANGED (a date of an entry that is "
                    + "not moved is what it was), NOT_FREEZABLE on confirmNotFreezable; REQUIRED, UNKNOWN_ID, "
                    + "REFERENCE_INACTIVE on transferKeyId and correctionKeyId; DATE_IN_FUTURE on occurredAt. With "
                    + "preview=true the answer has only preview, and the same is refused but a missing "
                    + "confirmNotFreezable (shown as notFreezable) and a missing key (keyRequired)."
                    + StockApi.CONFLICT_RULE)
    @ApiResponse(responseCode = StockApi.OK, description = StockApi.BOOKED,
            content = @Content(schema = @Schema(implementation = StockEntriesPatchResponse.class)))
    public BookingAnswer<StockEntriesPatchResponse> patch(@Valid @RequestBody StockEntriesPatchRequest request,
            @Parameter(description = StockApi.PREVIEW_RULE) @RequestParam(defaultValue = "false") boolean preview,
            @Parameter(description = StockApi.PREVIEW_KEY_RULE,
                    schema = @Schema(type = "string", format = StockApi.UUID_FORMAT))
            @RequestHeader(name = StockApi.IDEMPOTENCY_KEY, required = false) @Nullable String idempotencyKey,
            @Parameter(description = StockApi.CLIENT_RULE)
            @RequestHeader(name = BookingSources.CLIENT_HEADER, required = false) @Nullable String client) {
        StockEntryEdits edits = mapper.toEdits(request, sources.of(client));
        return preview ? BookingAnswer.of(mapper.toResponse(bulk.preview(edits)))
                : requests.once(idempotencyKey, OPERATION, request, () -> mapper.toResponse(bulk.change(edits)));
    }
}
