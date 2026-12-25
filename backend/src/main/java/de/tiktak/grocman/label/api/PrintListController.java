package de.tiktak.grocman.label.api;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.label.domain.PrintListService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The print list of the signed-in user (W27.1, W27.6). It names products, so it needs {@code MASTERDATA_READ}; changing
 * the own list changes no master data.
 */
@RestController
@RequestMapping(PrintListController.PATH)
@Tag(name = "labels")
public class PrintListController {

    static final String PATH = LabelController.PATH + "/print-list";

    private final PrintListService printList;
    private final LabelMapper mapper;

    public PrintListController(PrintListService printList, LabelMapper mapper) {
        this.printList = printList;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "getPrintList", summary = "The own print list, complete",
            description = "Kept until it is emptied; printing does not change it. Deleted products disappear from it.")
    public PrintListResponse get() {
        return mapper.toResponse(printList.get());
    }

    @PostMapping("/entries")
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "addToPrintList", summary = "Add products to the own print list; answers the whole list",
            description = "A product that is in the list already gets the copies in addition. The list holds at most "
                    + "500 products with 500 copies each. 400 VALIDATION_FAILED: UNKNOWN_ID on items[i].productId, "
                    + "MAX on items[i].copies when the sum is too large, PRINT_LIST_FULL on items; nothing is added "
                    + "then. 409 CONCURRENT_MODIFICATION when the same products are changed or deleted meanwhile.")
    public PrintListResponse add(@Valid @RequestBody PrintListAddRequest request) {
        return mapper.toResponse(printList.add(mapper.toItems(request.items())));
    }

    @PutMapping("/entries/{id}")
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "updatePrintListEntry", summary = "Set the number of labels of an entry",
            description = "409 CONCURRENT_MODIFICATION.")
    public PrintListEntryResponse update(@PathVariable long id,
            @Valid @RequestBody PrintListEntryUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(printList.changeCopies(id, version, request.copies()));
    }

    @DeleteMapping("/entries/{id}")
    @RequiresPermission(Permission.MASTERDATA_READ)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "removeFromPrintList", summary = "Take a product off the own print list",
            description = "409 CONCURRENT_MODIFICATION.")
    public void remove(@PathVariable long id,
            @Parameter(description = "The version read; alternatively as If-Match header.")
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        printList.remove(id, OptimisticLocking.requestedVersion(version, ifMatch));
    }

    @DeleteMapping
    @RequiresPermission(Permission.MASTERDATA_READ)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "clearPrintList", summary = "Empty the own print list",
            description = "Needs no version: the list as a whole has none. Also 204 when the list is empty already, "
                    + "or when it is emptied or an entry is changed or removed at the same moment. 409 "
                    + "CONCURRENT_MODIFICATION only when products are added at the very same moment: repeat the "
                    + "request.")
    public void clear() {
        printList.clear();
    }
}
