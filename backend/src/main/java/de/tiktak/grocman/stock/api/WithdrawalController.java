package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.stock.domain.BookingAnswer;
import de.tiktak.grocman.stock.domain.BookingRequests;
import de.tiktak.grocman.stock.domain.WithdrawalDraft;
import de.tiktak.grocman.stock.domain.WithdrawalService;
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

/** Consumption and spoilage (FM-BK-8, FM-BK-9, W19.2, W19.3). */
@RestController
@RequestMapping(WithdrawalController.PATH)
@Tag(name = "stock-bookings")
public class WithdrawalController {

    static final String PATH = "/api/v1/stock";
    private static final String CONSUMPTIONS = "/consumptions";
    private static final String SPOILAGES = "/spoilages";

    private final WithdrawalService withdrawals;
    private final BookingRequests requests;
    private final BookingSources sources;
    private final WithdrawalMapper mapper;

    public WithdrawalController(WithdrawalService withdrawals, BookingRequests requests, BookingSources sources,
            WithdrawalMapper mapper) {
        this.withdrawals = withdrawals;
        this.requests = requests;
        this.sources = sources;
        this.mapper = mapper;
    }

    @PostMapping(CONSUMPTIONS)
    @RequiresPermission(Permission.STOCK_BOOK)
    @Operation(operationId = "bookConsumption", summary = "Consume stock of products or from chosen stock entries",
            description = "All lines or none. Lines that name an entry are served before those that name a "
                    + "product; two lines that name the same entry add up. " + WithdrawalApi.ERRORS
                    + " and INSUFFICIENT_STOCK on amount (there is less of the product without a state; the field "
                    + "has INSUFFICIENT_STOCK_IN_STATE when the line names a state)"
                    + WithdrawalApi.SHORTAGES + " Besides, 400 PRODUCT_NOT_STOCK_TRACKED and BARCODE_NOT_OF_PRODUCT."
                    + StockApi.CONFLICT_RULE)
    @ApiResponse(responseCode = StockApi.OK, description = StockApi.BOOKED,
            content = @Content(schema = @Schema(implementation = WithdrawalResponse.class)))
    public BookingAnswer<WithdrawalResponse> consume(@Valid @RequestBody ConsumptionRequest request,
            @Parameter(description = WithdrawalApi.PREVIEW_RULE)
            @RequestParam(defaultValue = "false") boolean preview,
            @Parameter(description = WithdrawalApi.PREVIEW_KEY_RULE,
                    schema = @Schema(type = "string", format = StockApi.UUID_FORMAT))
            @RequestHeader(name = StockApi.IDEMPOTENCY_KEY, required = false) @Nullable String idempotencyKey,
            @Parameter(description = StockApi.CLIENT_RULE)
            @RequestHeader(name = BookingSources.CLIENT_HEADER, required = false) @Nullable String client) {
        return answer(mapper.toDraft(request, sources.of(client)), preview, idempotencyKey, CONSUMPTIONS, request);
    }

    @PostMapping(SPOILAGES)
    @RequiresPermission(Permission.STOCK_BOOK)
    @Operation(operationId = "bookSpoilage", summary = "Throw away stock entries or parts of them",
            description = "All lines or none; two lines that name the same entry add up. " + WithdrawalApi.ERRORS
                    + WithdrawalApi.SHORTAGES
                    + StockApi.CONFLICT_RULE)
    @ApiResponse(responseCode = StockApi.OK, description = StockApi.BOOKED,
            content = @Content(schema = @Schema(implementation = WithdrawalResponse.class)))
    public BookingAnswer<WithdrawalResponse> spoil(@Valid @RequestBody SpoilageRequest request,
            @Parameter(description = WithdrawalApi.PREVIEW_RULE)
            @RequestParam(defaultValue = "false") boolean preview,
            @Parameter(description = WithdrawalApi.PREVIEW_KEY_RULE,
                    schema = @Schema(type = "string", format = StockApi.UUID_FORMAT))
            @RequestHeader(name = StockApi.IDEMPOTENCY_KEY, required = false) @Nullable String idempotencyKey,
            @Parameter(description = StockApi.CLIENT_RULE)
            @RequestHeader(name = BookingSources.CLIENT_HEADER, required = false) @Nullable String client) {
        return answer(mapper.toDraft(request, sources.of(client)), preview, idempotencyKey, SPOILAGES, request);
    }

    private BookingAnswer<WithdrawalResponse> answer(WithdrawalDraft draft, boolean preview,
            @Nullable String idempotencyKey, String operation, Object request) {
        return preview ? BookingAnswer.of(mapper.toResponse(withdrawals.preview(draft)))
                : requests.once(idempotencyKey, PATH + operation, request,
                        () -> mapper.toResponse(withdrawals.book(draft)));
    }
}
