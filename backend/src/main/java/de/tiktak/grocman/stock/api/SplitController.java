package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.stock.domain.BookingAnswer;
import de.tiktak.grocman.stock.domain.BookingRequests;
import de.tiktak.grocman.stock.domain.SplitDraft;
import de.tiktak.grocman.stock.domain.SplitService;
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

/** Splits (FM-BK-13, W20.2). */
@RestController
@RequestMapping(SplitController.PATH)
@Tag(name = "stock-bookings")
public class SplitController {

    static final String PATH = "/api/v1/stock/splits";

    private final SplitService splits;
    private final BookingRequests requests;
    private final BookingSources sources;
    private final DivisionMapper mapper;

    public SplitController(SplitService splits, BookingRequests requests, BookingSources sources,
            DivisionMapper mapper) {
        this.splits = splits;
        this.requests = requests;
        this.sources = sources;
        this.mapper = mapper;
    }

    @PostMapping
    @RequiresPermission(Permission.STOCK_BOOK)
    @Operation(operationId = "bookSplit", summary = "Split a stock entry",
            description = "Every part becomes an entry of its own, the rest stays in the entry. Parts inherit "
                    + "everything they do not name, the note included. " + StockApi.DIVISION_ERRORS
                    + "Besides, 400 " + StockApi.EMPTY_FIELD_ERROR + " and 422 SPLIT_NOTHING_LEFT."
                    + StockApi.CONFLICT_RULE)
    @ApiResponse(responseCode = StockApi.OK, description = StockApi.BOOKED,
            content = @Content(schema = @Schema(implementation = DivisionResponse.class)))
    public BookingAnswer<DivisionResponse> book(@Valid @RequestBody SplitRequest request,
            @Parameter(description = StockApi.PREVIEW_RULE) @RequestParam(defaultValue = "false") boolean preview,
            @Parameter(description = StockApi.PREVIEW_KEY_RULE,
                    schema = @Schema(type = "string", format = StockApi.UUID_FORMAT))
            @RequestHeader(name = StockApi.IDEMPOTENCY_KEY, required = false) @Nullable String idempotencyKey,
            @Parameter(description = StockApi.CLIENT_RULE)
            @RequestHeader(name = BookingSources.CLIENT_HEADER, required = false) @Nullable String client) {
        SplitDraft draft = mapper.toDraft(request, sources.of(client));
        return preview ? BookingAnswer.of(mapper.toResponse(splits.preview(draft)))
                : requests.once(idempotencyKey, PATH, request, () -> mapper.toResponse(splits.book(draft)));
    }
}
