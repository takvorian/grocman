package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.stock.domain.BookingAnswer;
import de.tiktak.grocman.stock.domain.BookingRequests;
import de.tiktak.grocman.stock.domain.MergeDraft;
import de.tiktak.grocman.stock.domain.MergeService;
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

/** Merges (FM-BK-14, W20.3). */
@RestController
@RequestMapping(MergeController.PATH)
@Tag(name = "stock-bookings")
public class MergeController {

    static final String PATH = "/api/v1/stock/merges";

    private final MergeService merges;
    private final BookingRequests requests;
    private final BookingSources sources;
    private final MergeMapper mapper;

    public MergeController(MergeService merges, BookingRequests requests, BookingSources sources,
            MergeMapper mapper) {
        this.merges = merges;
        this.requests = requests;
        this.sources = sources;
        this.mapper = mapper;
    }

    @PostMapping
    @RequiresPermission(Permission.STOCK_BOOK)
    @Operation(operationId = "bookMerge", summary = "Pour stock entries of one product together",
            description = "The target takes up the other entries, which are used up. 422 STOCK_ENTRY_CLOSED comes "
                    + "before everything else, then 409 CONCURRENT_MODIFICATION on entries[i].version, then 422 "
                    + "MERGE_NOT_POSSIBLE with MERGE_PRODUCT_DIFFERS or MERGE_STATE_DIFFERS on "
                    + "entries[i].stockEntryId, compared with the target. 400 names every other rule "
                    + "violated: UNKNOWN_ID and DUPLICATE on entries[i].stockEntryId, "
                    + "MERGE_TARGET_UNKNOWN on targetEntryId, RESULT_AMOUNT_OUT_OF_RANGE on "
                    + "entries, REFERENCE_INACTIVE and UNKNOWN_ID on locationId, NEVER_EXPIRES and INVALID on dueDate, "
                    + "MERGE_HAS_OPENED on opened, " + StockApi.EMPTY_FIELD_ERROR + ", "
                    + "NOT_FREEZABLE on confirmNotFreezable. All of it also with preview=true, except NOT_FREEZABLE."
                    + StockApi.CONFLICT_RULE)
    @ApiResponse(responseCode = StockApi.OK, description = StockApi.BOOKED,
            content = @Content(schema = @Schema(implementation = MergeResponse.class)))
    public BookingAnswer<MergeResponse> book(@Valid @RequestBody MergeRequest request,
            @Parameter(description = StockApi.PREVIEW_RULE) @RequestParam(defaultValue = "false") boolean preview,
            @Parameter(description = StockApi.PREVIEW_KEY_RULE,
                    schema = @Schema(type = "string", format = StockApi.UUID_FORMAT))
            @RequestHeader(name = StockApi.IDEMPOTENCY_KEY, required = false) @Nullable String idempotencyKey,
            @Parameter(description = StockApi.CLIENT_RULE)
            @RequestHeader(name = BookingSources.CLIENT_HEADER, required = false) @Nullable String client) {
        MergeDraft draft = mapper.toDraft(request, sources.of(client));
        return preview ? BookingAnswer.of(mapper.toResponse(merges.preview(draft)))
                : requests.once(idempotencyKey, PATH, request, () -> mapper.toResponse(merges.book(draft)));
    }
}
