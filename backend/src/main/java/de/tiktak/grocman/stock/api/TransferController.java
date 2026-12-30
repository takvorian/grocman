package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.stock.domain.BookingAnswer;
import de.tiktak.grocman.stock.domain.BookingRequests;
import de.tiktak.grocman.stock.domain.TransferDraft;
import de.tiktak.grocman.stock.domain.TransferService;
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

/** Transfers (FM-BK-11, FM-BK-12, W20.1). */
@RestController
@RequestMapping(TransferController.PATH)
@Tag(name = "stock-bookings")
public class TransferController {

    static final String PATH = "/api/v1/stock/transfers";

    private final TransferService transfers;
    private final BookingRequests requests;
    private final BookingSources sources;
    private final DivisionMapper mapper;

    public TransferController(TransferService transfers, BookingRequests requests, BookingSources sources,
            DivisionMapper mapper) {
        this.transfers = transfers;
        this.requests = requests;
        this.sources = sources;
        this.mapper = mapper;
    }

    @PostMapping
    @RequiresPermission(Permission.STOCK_BOOK)
    @Operation(operationId = "bookTransfer", summary = "Move stock entries or parts of them to another location",
            description = "All lines or none. A part becomes an entry of its own; nothing is merged with stock that is "
                    + "there already. " + StockApi.DIVISION_ERRORS + "Besides, 400 " + StockApi.EMPTY_FIELD_ERROR
                    + ", SAME_LOCATION on locationId and DUPLICATE on stockEntryId (an entry may be named once)."
                    + StockApi.CONFLICT_RULE)
    @ApiResponse(responseCode = StockApi.OK, description = StockApi.BOOKED,
            content = @Content(schema = @Schema(implementation = DivisionResponse.class)))
    public BookingAnswer<DivisionResponse> book(@Valid @RequestBody TransferRequest request,
            @Parameter(description = StockApi.PREVIEW_RULE) @RequestParam(defaultValue = "false") boolean preview,
            @Parameter(description = StockApi.PREVIEW_KEY_RULE,
                    schema = @Schema(type = "string", format = StockApi.UUID_FORMAT))
            @RequestHeader(name = StockApi.IDEMPOTENCY_KEY, required = false) @Nullable String idempotencyKey,
            @Parameter(description = StockApi.CLIENT_RULE)
            @RequestHeader(name = BookingSources.CLIENT_HEADER, required = false) @Nullable String client) {
        TransferDraft draft = mapper.toDraft(request, sources.of(client));
        return preview ? BookingAnswer.of(mapper.toResponse(transfers.preview(draft)))
                : requests.once(idempotencyKey, PATH, request, () -> mapper.toResponse(transfers.book(draft)));
    }
}
