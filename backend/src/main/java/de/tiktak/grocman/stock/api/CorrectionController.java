package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.stock.domain.BookingAnswer;
import de.tiktak.grocman.stock.domain.BookingRequests;
import de.tiktak.grocman.stock.domain.BookingSource;
import de.tiktak.grocman.stock.domain.CorrectionService;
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

/** Corrections of the stock (FM-BK-16, W03.7). */
@RestController
@RequestMapping(CorrectionController.PATH)
@Tag(name = "stock-bookings")
public class CorrectionController {

    static final String PATH = "/api/v1/stock/corrections";

    private final CorrectionService corrections;
    private final BookingRequests requests;
    private final BookingSources sources;
    private final CorrectionMapper mapper;

    public CorrectionController(CorrectionService corrections, BookingRequests requests, BookingSources sources,
            CorrectionMapper mapper) {
        this.corrections = corrections;
        this.requests = requests;
        this.sources = sources;
        this.mapper = mapper;
    }

    @PostMapping
    @RequiresPermission(Permission.STOCK_BOOK)
    @Operation(operationId = "bookCorrection", summary = "Set stock entries right, or enter stock that was found",
            description = "Books an INVENTORY transaction, all lines or none. A line with stockEntryId says what is "
                    + "there now: the amount, the due date, the day to chill from; the row shows the difference, 0 "
                    + "when only dates change. A line with productId creates an entry by the rules of a purchase. 400 "
                    + "names every violated rule on lines[i].…: REQUIRED (neither stockEntryId nor productId, version, "
                    + "unit beside amount; what a purchase needs), NOT_APPLICABLE (a property of the other kind of "
                    + "line, false included, or a date both given and cleared), "
                    + StockApi.EMPTY_FIELD_ERROR + ", UNKNOWN_ID, DUPLICATE (an entry "
                    + "twice), NOTHING_CHANGED, NEVER_EXPIRES, CONVERSION_NOT_FOUND on unit, "
                    + "CONVERSION_OUT_OF_RANGE on amount, and those of a purchase line for stock that was "
                    + "found, which has to be of an active product whose stock is tracked (REFERENCE_INACTIVE, "
                    + "PRODUCT_NOT_STOCK_TRACKED); REQUIRED on keyId. " + StockApi.NAMES_RULE + "422 "
                    + "STOCK_ENTRY_CLOSED on lines[i].stockEntryId, before all of these but the form of the single "
                    + "values, to which a record given twice or by a blank name belongs: the entry is used up; reverse "
                    + "the booking that closed it, or enter the stock as found. With preview=true the answer has only "
                    + "preview, and the same is refused with three exceptions: a missing confirmNotFreezable (shown as "
                    + "notFreezable), a missing key (keyRequired), and a missing amount, unit or location of stock "
                    + "that was found, which gets the proposals as in the preview of a purchase. "
                    + StockApi.UNIT_ONLY_PROPOSED
                    + StockApi.CONFLICT_RULE + " It names lines[i].version when the entry is not as the user has seen "
                    + "it, also when only its note, container or tare was changed.")
    @ApiResponse(responseCode = StockApi.OK, description = StockApi.BOOKED,
            content = @Content(schema = @Schema(implementation = CorrectionResponse.class)))
    public BookingAnswer<CorrectionResponse> book(@Valid @RequestBody CorrectionRequest request,
            @Parameter(description = "true: only show what would be booked; nothing is booked and Idempotency-Key is "
                    + "not needed.")
            @RequestParam(defaultValue = "false") boolean preview,
            @Parameter(description = "Not needed with preview=true. " + StockApi.IDEMPOTENCY_RULE,
                    schema = @Schema(type = "string", format = StockApi.UUID_FORMAT))
            @RequestHeader(name = StockApi.IDEMPOTENCY_KEY, required = false) @Nullable String idempotencyKey,
            @Parameter(description = StockApi.CLIENT_RULE)
            @RequestHeader(name = BookingSources.CLIENT_HEADER, required = false) @Nullable String client) {
        BookingSource source = sources.of(client);
        return preview ? BookingAnswer.of(mapper.toResponse(corrections.preview(mapper.toDraft(request, source))))
                : requests.once(idempotencyKey, PATH, request,
                        () -> mapper.toResponse(corrections.book(mapper.toDraft(request, source))));
    }
}
