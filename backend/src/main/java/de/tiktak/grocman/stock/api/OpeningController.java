package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.stock.domain.BookingAnswer;
import de.tiktak.grocman.stock.domain.BookingRequests;
import de.tiktak.grocman.stock.domain.OpeningDraft;
import de.tiktak.grocman.stock.domain.OpeningService;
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

/** Openings (FM-BK-10, W19.4). */
@RestController
@RequestMapping(OpeningController.PATH)
@Tag(name = "stock-bookings")
public class OpeningController {

    static final String PATH = "/api/v1/stock/openings";

    private final OpeningService openings;
    private final BookingRequests requests;
    private final BookingSources sources;
    private final DivisionMapper mapper;

    public OpeningController(OpeningService openings, BookingRequests requests, BookingSources sources,
            DivisionMapper mapper) {
        this.openings = openings;
        this.requests = requests;
        this.sources = sources;
        this.mapper = mapper;
    }

    @PostMapping
    @RequiresPermission(Permission.STOCK_BOOK)
    @Operation(operationId = "bookOpening", summary = "Open a stock entry or a part of it",
            description = "An opened part becomes an entry of its own. " + StockApi.DIVISION_ERRORS
                    + "Besides, 422 STOCK_ENTRY_OPENED on stockEntryId." + StockApi.CONFLICT_RULE)
    @ApiResponse(responseCode = StockApi.OK, description = StockApi.BOOKED,
            content = @Content(schema = @Schema(implementation = DivisionResponse.class)))
    public BookingAnswer<DivisionResponse> book(@Valid @RequestBody OpeningRequest request,
            @Parameter(description = StockApi.PREVIEW_RULE) @RequestParam(defaultValue = "false") boolean preview,
            @Parameter(description = StockApi.PREVIEW_KEY_RULE,
                    schema = @Schema(type = "string", format = StockApi.UUID_FORMAT))
            @RequestHeader(name = StockApi.IDEMPOTENCY_KEY, required = false) @Nullable String idempotencyKey,
            @Parameter(description = StockApi.CLIENT_RULE)
            @RequestHeader(name = BookingSources.CLIENT_HEADER, required = false) @Nullable String client) {
        OpeningDraft draft = mapper.toDraft(request, sources.of(client));
        return preview ? BookingAnswer.of(mapper.toResponse(openings.preview(draft)))
                : requests.once(idempotencyKey, PATH, request, () -> mapper.toResponse(openings.book(draft)));
    }
}
