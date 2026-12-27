package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.CsvDownload;
import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.stock.domain.JournalExportService;
import de.tiktak.grocman.stock.domain.JournalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Locale;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.ResolvableType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

/**
 * The journal: everything booked, its sums and its export (FM-BK-18, W21). Open with either permission, like a single
 * transaction: who sees the stock sees its bookings, who reads the journal need not see the stock.
 */
@RestController
@RequestMapping(StockTransactionController.PATH)
@Tag(name = "stock-transactions")
public class JournalController {

    /** The latest first; rows of the same moment in the opposite order of their booking. */
    private static final List<String> LATEST_FIRST = List.of("occurredAt,desc", "id,desc");
    private static final String FILE_NAME = "journal.csv";

    private final JournalService journal;
    private final JournalExportService exports;
    private final JournalMapper mapper;

    public JournalController(JournalService journal, JournalExportService exports, JournalMapper mapper) {
        this.journal = journal;
        this.exports = exports;
        this.mapper = mapper;
    }

    /** Data binding would take an empty filter for "any" and the first of several: more than was asked for. */
    @InitBinder
    void rejectUnusableFilters(WebDataBinder binder, WebRequest request) {
        ResolvableType target = binder.getTargetType();
        if (target != null && target.resolve() == JournalListFilter.class) {
            JournalListFilter.requireUsable(request.getParameterMap());
        }
    }

    @GetMapping
    @RequiresPermission({Permission.STOCK_READ, Permission.JOURNAL_READ})
    @Operation(operationId = "listStockJournal", summary = "The journal: booking rows with their transactions",
            description = "Without sort parameter the latest first. The sort property location is the one after the "
                    + "booking; type and source sort by their codes, not by the labels. 400 INVALID on a filter that "
                    + "is empty or cannot be read, PERIOD_REVERSED on before.")
    @SortableFields({"occurredAt", "createdAt", "type", "product", "amount", "location", "source", "id"})
    public PageResponse<JournalRowResponse> list(@ParameterObject PageQuery query,
            @ParameterObject @Valid JournalListFilter filter) {
        return PageResponse.of(journal.rows(filter.toFilter(), Paging.toPageable(sorted(query))),
                mapper::toResponse);
    }

    @GetMapping("/totals")
    @RequiresPermission({Permission.STOCK_READ, Permission.JOURNAL_READ})
    @Operation(operationId = "getStockJournalTotals",
            summary = "The sums of the journal: receipts, consumption, spoilage, corrections",
            description = "Over everything the filter finds, not only one page; the filters are those of "
                    + "listStockJournal. A booking that was reversed counts nowhere, nor does its reversal, also when "
                    + "only one of them lies in the period; with reversed=true or reversal=true all sums are therefore "
                    + "0 beside a list that is not empty. Rows without a price are left out of the values and "
                    + "counted. Amounts of different stock units are not added.")
    public JournalTotalsResponse totals(@ParameterObject @Valid JournalListFilter filter) {
        return mapper.toResponse(journal.totals(filter.toFilter()));
    }

    @GetMapping("/users")
    @RequiresPermission({Permission.STOCK_READ, Permission.JOURNAL_READ})
    @Operation(operationId = "listStockJournalUsers", summary = "The users who have booked",
            description = "The choices of the filter userId, by name; deleted users come last. At most 500.")
    public List<JournalUserResponse> users() {
        return journal.users().stream().map(mapper::toResponse).toList();
    }

    @GetMapping("/export")
    @RequiresPermission({Permission.STOCK_READ, Permission.JOURNAL_READ})
    @Operation(operationId = "exportStockJournal", summary = "The filtered journal as CSV file",
            description = "Filters and sort order are those of listStockJournal; page and size have no effect: all "
                    + "rows found are exported, at most 10000 (422 JOURNAL_EXPORT_TOO_LARGE). UTF-8 with byte-order "
                    + "mark, lines end with CRLF, cells quoted per RFC 4180. Accept-Language chooses the language of "
                    + "the column heads and labels, and separator and decimal mark (German: semicolon and comma). "
                    + "Times are YYYY-MM-DD HH:mm:ss in the time zone of the installation, beside them in UTC as "
                    + "ISO-8601; dates are YYYY-MM-DD. A text that "
                    + "a spreadsheet would run as a formula is preceded by an apostrophe.")
    @ApiResponse(responseCode = StockApi.OK, content = @Content(mediaType = CsvDownload.MEDIA_TYPE,
            schema = @Schema(type = "string", description = "The file, see the description of the operation.")))
    @SortableFields({"occurredAt", "createdAt", "type", "product", "amount", "location", "source", "id"})
    public ResponseEntity<byte[]> export(@ParameterObject PageQuery query,
            @ParameterObject @Valid JournalListFilter filter, @Parameter(hidden = true) Locale locale) {
        return CsvDownload.of(FILE_NAME, exports.export(filter.toFilter(),
                Paging.toPageable(sorted(new PageQuery(null, null, query.sort()))).getSort(), locale));
    }

    private static PageQuery sorted(PageQuery query) {
        return query.sort() == null || query.sort().isEmpty()
                ? new PageQuery(query.page(), query.size(), LATEST_FIRST) : query;
    }
}
