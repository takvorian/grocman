package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.stock.domain.BookingAnswer;
import de.tiktak.grocman.stock.domain.BookingRequests;
import de.tiktak.grocman.stock.domain.StateChangeDraft;
import de.tiktak.grocman.stock.domain.StateChangeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** State changes (FM-BK-15, W20.4). */
@RestController
@RequestMapping(StateChangeController.PATH)
@Tag(name = "stock-bookings")
public class StateChangeController {

    static final String PATH = "/api/v1/stock/state-changes";

    private final StateChangeService changes;
    private final BookingRequests requests;
    private final BookingSources sources;
    private final StateChangeMapper mapper;

    public StateChangeController(StateChangeService changes, BookingRequests requests, BookingSources sources,
            StateChangeMapper mapper) {
        this.changes = changes;
        this.requests = requests;
        this.sources = sources;
        this.mapper = mapper;
    }

    @PostMapping
    @RequiresPermission(Permission.STOCK_BOOK)
    @Operation(operationId = "bookStateChange", summary = "Give stock entries or parts of them another state",
            description = "All lines or none. A part becomes an entry of its own; the value stays, whatever the "
                    + "amount that comes out. 422 STATE_CHANGE_NOT_POSSIBLE on actionId when the product has no such "
                    + "action in the present state of the entry, after STOCK_ENTRY_CLOSED and an outdated version and "
                    + "before everything else. "
                    + StockApi.DIVISION_ERRORS + "Besides, 400 " + StockApi.EMPTY_FIELD_ERROR
                    + ", DUPLICATE on stockEntryId (an entry may be named once), "
                    + "REFERENCE_INACTIVE on actionId, TARGET_STATE_INACTIVE there (the new state is inactive), "
                    + "and on resultAmount RESULT_AMOUNT_OUT_OF_RANGE (0 after rounding, or too large) "
                    + "and PRICE_OUT_OF_RANGE."
                    + StockApi.CONFLICT_RULE)
    @ApiResponse(responseCode = StockApi.OK, description = StockApi.BOOKED,
            content = @Content(schema = @Schema(implementation = StateChangeResponse.class)))
    public BookingAnswer<StateChangeResponse> book(@Valid @RequestBody StateChangeRequest request,
            @Parameter(description = StockApi.PREVIEW_RULE) @RequestParam(defaultValue = "false") boolean preview,
            @Parameter(description = StockApi.PREVIEW_KEY_RULE,
                    schema = @Schema(type = "string", format = StockApi.UUID_FORMAT))
            @RequestHeader(name = StockApi.IDEMPOTENCY_KEY, required = false) @Nullable String idempotencyKey,
            @Parameter(description = StockApi.CLIENT_RULE)
            @RequestHeader(name = BookingSources.CLIENT_HEADER, required = false) @Nullable String client) {
        StateChangeDraft draft = mapper.toDraft(request, sources.of(client));
        return preview ? BookingAnswer.of(mapper.toResponse(changes.preview(draft)))
                : requests.once(idempotencyKey, PATH, request, () -> mapper.toResponse(changes.book(draft)));
    }
}
