package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.masterdata.domain.ProductTransitionService;
import de.tiktak.grocman.masterdata.domain.TransitionFilter;
import de.tiktak.grocman.masterdata.domain.TransitionView;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
 * State transitions per product (FM-ST-1, W09.2, W09.3). Read with {@code MASTERDATA_READ}, changed with
 * {@code MASTERDATA_WRITE}. The version of the product does not change with its transitions.
 */
@RestController
@RequestMapping(ProductTransitionController.PATH)
@Tag(name = "product-transitions")
public class ProductTransitionController {

    static final String PATH = "/api/v1/product-transitions";
    private static final String PRODUCT = "product";
    private static final String RULES = "400 names every violated rule: UNKNOWN_ID, REFERENCE_INACTIVE (an inactive "
            + "record chosen anew), STATE_UNCHANGED on toStateId, NOT_NULL (REPLACE and EARLIEST need dueDays) or "
            + "DUE_DATE_KEPT (KEEP has none) on dueDays. 409 TRANSITION_EXISTS on actionId: the product has a "
            + "transition for this action and from-state; CONCURRENT_MODIFICATION (also when a record it refers to was "
            + "deleted meanwhile).";

    private final ProductTransitionService transitions;
    private final TransitionMapper mapper;

    public ProductTransitionController(ProductTransitionService transitions, TransitionMapper mapper) {
        this.transitions = transitions;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "listProductTransitions", summary = "State transitions per product",
            description = "Without sort parameter by product. Transitions without a value of the sort property (such "
                    + "as fromState: fresh) come last.")
    @SortableFields({PRODUCT, "action", "fromState", "toState", "dueMode", "dueDays", "targetLocation", "yieldFactor",
        "id"})
    public PageResponse<TransitionResponse> list(@ParameterObject PageQuery query,
            @Parameter(description = "Part of the product name, ignoring case and accents, taken literally.")
            @RequestParam(required = false) @Size(max = MasterDataApi.TEXT_FILTER_MAX_LENGTH) @Nullable String q,
            @RequestParam(required = false) @Nullable Long productId,
            @RequestParam(required = false) @Nullable Long actionId,
            @Parameter(description = "Transitions from or to this state.")
            @RequestParam(required = false) @Nullable Long stateId) {
        return PageResponse.of(transitions.list(new TransitionFilter(q, productId, actionId, stateId),
                Paging.toPageable(SortDefaults.orDefault(query, PRODUCT))), mapper::toResponse);
    }

    @GetMapping("/{id}")
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "getProductTransition", summary = "One state transition")
    public TransitionResponse get(@PathVariable long id) {
        return mapper.toResponse(transitions.get(id));
    }

    @PostMapping
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createProductTransition", summary = "Add a state transition to a product",
            description = RULES)
    public ResponseEntity<TransitionResponse> create(@Valid @RequestBody TransitionCreateRequest request) {
        TransitionView created = transitions.create(request.productId(), mapper.toDraft(request));
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(mapper.toResponse(created));
    }

    @PostMapping("/{id}/copies")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "copyProductTransition", summary = "Copy a state transition to several products",
            description = "All products get it or none. Every product refused is named on productIds[i]: UNKNOWN_ID, "
                    + "REFERENCE_INACTIVE, DUPLICATE (named twice), TRANSITION_EXISTS (it has a transition for this "
                    + "action and from-state). An action, state or location of the transition that is inactive cannot "
                    + "be copied: REFERENCE_INACTIVE on actionId, fromStateId, toStateId or targetLocationId. 409 "
                    + "TRANSITION_EXISTS when nothing else is wrong, 400 otherwise; 409 CONCURRENT_MODIFICATION when "
                    + "a record was deleted meanwhile.")
    public TransitionCopyResponse copy(@PathVariable long id, @Valid @RequestBody TransitionCopyRequest request) {
        return mapper.toResponse(transitions.copy(id, request.productIds()));
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "updateProductTransition", summary = "Replace every field of a state transition",
            description = "The transition stays with its product. " + RULES)
    public TransitionResponse update(@PathVariable long id, @Valid @RequestBody TransitionUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(transitions.update(id, version, mapper.toDraft(request)));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteProductTransition", summary = "Delete a state transition",
            description = "Stock keeps the state it has. 409 CONCURRENT_MODIFICATION.")
    public void delete(@PathVariable long id,
            @Parameter(description = MasterDataApi.VERSION_DESCRIPTION)
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        transitions.delete(id, OptimisticLocking.requestedVersion(version, ifMatch));
    }
}
