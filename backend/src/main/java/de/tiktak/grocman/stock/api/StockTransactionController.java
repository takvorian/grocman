package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.stock.domain.BookingAnswer;
import de.tiktak.grocman.stock.domain.BookingHead;
import de.tiktak.grocman.stock.domain.BookingRequests;
import de.tiktak.grocman.stock.domain.ReversalService;
import de.tiktak.grocman.stock.domain.StockQueries;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Stock transactions and their reversal (FM-BK-1, FM-BK-3). */
@RestController
@RequestMapping(StockTransactionController.PATH)
@Tag(name = "stock-transactions")
public class StockTransactionController {

    static final String PATH = "/api/v1/stock-transactions";

    private final StockQueries queries;
    private final ReversalService reversals;
    private final BookingRequests requests;
    private final BookingSources sources;
    private final StockMapper mapper;

    public StockTransactionController(StockQueries queries, ReversalService reversals, BookingRequests requests,
            BookingSources sources, StockMapper mapper) {
        this.queries = queries;
        this.reversals = reversals;
        this.requests = requests;
        this.sources = sources;
        this.mapper = mapper;
    }

    /**
     * Either permission: who sees the stock may follow a booking of an entry on its page, who reads the journal
     * opens its lines, and one does not imply the other.
     */
    @GetMapping("/{id}")
    @RequiresPermission({Permission.STOCK_READ, Permission.JOURNAL_READ})
    @Operation(operationId = "getStockTransaction", summary = "One stock transaction with its rows")
    public StockTransactionResponse get(@PathVariable long id) {
        return mapper.toResponse(queries.transaction(id));
    }

    @PostMapping("/{id}/reversal")
    @RequiresPermission(Permission.STOCK_REVERSE)
    @Operation(operationId = "reverseStockTransaction", summary = "Undo a stock transaction",
            description = "Books a REVERSAL that puts every entry back as it was; an entry the transaction created is "
                    + "closed with the amount 0. A container type or tare changed without a booking since stays. 422 "
                    + "REVERSAL_BLOCKED: later transactions changed the same entries, blockedBy lists them, oldest "
                    + "first; reverse them first. 422 REVERSAL_IMPORTED (an import booked it: correct the stock "
                    + "instead), REVERSAL_NOT_REVERSIBLE (a reversal), REVERSAL_UNIT_CHANGED (the product has another "
                    + "stock unit now). 409 ALREADY_REVERSED. 400 on keyId as for every booking."
                    + StockApi.CONFLICT_RULE)
    @ApiResponse(responseCode = StockApi.OK, description = StockApi.BOOKED,
            content = @Content(schema = @Schema(implementation = BookingResponse.class)))
    public BookingAnswer<BookingResponse> reverse(@PathVariable long id, @Valid @RequestBody ReversalRequest request,
            @Parameter(description = StockApi.IDEMPOTENCY_RULE, required = true,
                    schema = @Schema(type = "string", format = StockApi.UUID_FORMAT))
            @RequestHeader(name = StockApi.IDEMPOTENCY_KEY, required = false) @Nullable String idempotencyKey,
            @Parameter(description = StockApi.CLIENT_RULE)
            @RequestHeader(name = BookingSources.CLIENT_HEADER, required = false) @Nullable String client) {
        BookingHead head = new BookingHead(request.keyId(), null, request.note(), sources.of(client));
        return requests.once(idempotencyKey, PATH + "/" + id + "/reversal", request,
                () -> mapper.toResponse(reversals.reverse(id, head)));
    }
}
