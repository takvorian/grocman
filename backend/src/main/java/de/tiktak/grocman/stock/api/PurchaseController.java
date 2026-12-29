package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.stock.domain.BookingAnswer;
import de.tiktak.grocman.stock.domain.BookingRequests;
import de.tiktak.grocman.stock.domain.BookingSource;
import de.tiktak.grocman.stock.domain.PurchaseService;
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

/** Purchases (FM-BK-7, W19.1). */
@RestController
@RequestMapping(PurchaseController.PATH)
@Tag(name = "stock-bookings")
public class PurchaseController {

    static final String PATH = "/api/v1/stock/purchases";

    private final PurchaseService purchases;
    private final BookingRequests requests;
    private final BookingSources sources;
    private final PurchaseMapper mapper;

    public PurchaseController(PurchaseService purchases, BookingRequests requests, BookingSources sources,
            PurchaseMapper mapper) {
        this.purchases = purchases;
        this.requests = requests;
        this.sources = sources;
        this.mapper = mapper;
    }

    @PostMapping
    @RequiresPermission(Permission.STOCK_BOOK)
    @Operation(operationId = "bookPurchase", summary = "Book a purchase: one new stock entry per line",
            description = "All lines or none. 400 names every violated rule on lines[i].…: REQUIRED (amount, unit and "
                    + "location without a proposal; keyId when the key type requires one), UNKNOWN_ID, UNIT_UNKNOWN, "
                    + "REFERENCE_INACTIVE, BARCODE_NOT_OF_PRODUCT, PRODUCT_NOT_STOCK_TRACKED, NEVER_EXPIRES, "
                    + "DATE_IN_FUTURE, CONVERSION_NOT_FOUND on unit (it does not convert into the stock unit), "
                    + "CONVERSION_OUT_OF_RANGE on amount (too large or too small in the stock unit), "
                    + "NOT_FREEZABLE on confirmNotFreezable, " + StockApi.EMPTY_FIELD_ERROR + ". " + StockApi.NAMES_RULE
                    + "With preview=true the answer has only preview; amount, unit, location and key may then be "
                    + "missing. " + StockApi.UNIT_ONLY_PROPOSED + StockApi.CONFLICT_RULE)
    @ApiResponse(responseCode = StockApi.OK, description = StockApi.BOOKED,
            content = @Content(schema = @Schema(implementation = PurchaseResponse.class)))
    public BookingAnswer<PurchaseResponse> book(@Valid @RequestBody PurchaseRequest request,
            @Parameter(description = "true: only show what would be booked, with all proposals; nothing is booked and "
                    + "Idempotency-Key is not needed.")
            @RequestParam(defaultValue = "false") boolean preview,
            @Parameter(description = "Not needed with preview=true. " + StockApi.IDEMPOTENCY_RULE,
                    schema = @Schema(type = "string", format = StockApi.UUID_FORMAT))
            @RequestHeader(name = StockApi.IDEMPOTENCY_KEY, required = false) @Nullable String idempotencyKey,
            @Parameter(description = StockApi.CLIENT_RULE)
            @RequestHeader(name = BookingSources.CLIENT_HEADER, required = false) @Nullable String client) {
        BookingSource source = sources.of(client);
        return preview ? BookingAnswer.of(mapper.toResponse(purchases.preview(mapper.toDraft(request, source))))
                : requests.once(idempotencyKey, PATH, request,
                        () -> mapper.toResponse(purchases.book(mapper.toDraft(request, source))));
    }
}
