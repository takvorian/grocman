package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.api.Paging;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.masterdata.domain.ProductGroupOrderService;
import de.tiktak.grocman.masterdata.domain.ProductGroupService;
import de.tiktak.grocman.masterdata.domain.ProductGroupView;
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
 * Product groups and their order, default and per store (FM-L-3, W10.2, W10.3). Read with {@code MASTERDATA_READ},
 * changed with {@code MASTERDATA_WRITE}.
 */
@RestController
@RequestMapping(ProductGroupController.PATH)
@Tag(name = "product-groups")
public class ProductGroupController {

    static final String PATH = "/api/v1/product-groups";
    private static final String SORT_ORDER = "sortOrder";
    private static final String STORE_PARAMETER = "The store; without it the default order.";

    private final ProductGroupService groups;
    private final ProductGroupOrderService orders;
    private final ProductGroupMapper mapper;

    public ProductGroupController(ProductGroupService groups, ProductGroupOrderService orders,
            ProductGroupMapper mapper) {
        this.groups = groups;
        this.orders = orders;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "listProductGroups", summary = "Product groups with their use counts",
            description = "Without sort parameter in the default order "
                    + "(sortOrder). The order of a store: GET /product-groups/order?storeId=.")
    @SortableFields({"name", "sortOrder", "active", "id"})
    public PageResponse<ProductGroupResponse> list(@ParameterObject PageQuery query,
            @Parameter(description = "Part of the name, ignoring case and accents, taken literally.")
            @RequestParam(required = false) @Size(max = MasterDataApi.TEXT_FILTER_MAX_LENGTH) @Nullable String q,
            @Parameter(description = "Only active (true) or only inactive (false) product groups.")
            @RequestParam(required = false) @Nullable Boolean active) {
        return PageResponse.of(groups.list(q, active,
                Paging.toPageable(SortDefaults.orDefault(query, SORT_ORDER))),
                mapper::toResponse);
    }

    @GetMapping("/{id}")
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "getProductGroup", summary = "One product group")
    public ProductGroupResponse get(@PathVariable long id) {
        return mapper.toResponse(groups.get(id));
    }

    @PostMapping
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createProductGroup", summary = "Add a product group at the end of the default order",
            description = "Stores with an own order show it after the groups they placed. 409 NAME_NOT_UNIQUE.")
    public ResponseEntity<ProductGroupResponse> create(@Valid @RequestBody ProductGroupCreateRequest request) {
        ProductGroupView created = groups.create(mapper.toDraft(request));
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(mapper.toResponse(created));
    }

    @GetMapping("/order")
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "getProductGroupOrder", summary = "The order of all product groups that applies",
            description = "With storeId the store's own order if it has one (own = true), else the default order. "
                    + "Groups without a position in the store's own order (created after it was saved) follow the "
                    + "placed ones in default order. Inactive groups keep their place. 404 for an unknown store.")
    public ProductGroupOrderResponse getOrder(
            @Parameter(description = STORE_PARAMETER) @RequestParam(required = false) @Nullable Long storeId) {
        return mapper.toResponse(orders.effectiveOrder(storeId));
    }

    @PutMapping("/order")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "saveProductGroupOrder", summary = "Save the default order or a store's own order",
            description = "The list names every product group exactly once with the version of its entry in GET "
                    + "/product-groups/order (absent where that had none). For the default order (without storeId) "
                    + "that version is the product group's own version: a rename and a reorder of the same group "
                    + "conflict, and the later one gets 409. For a store's own order it is the version of the "
                    + "group's position there. 400 VALIDATION_FAILED with DUPLICATE, a missing id "
                    + "or, for the default order, a missing version; 409 "
                    + "ORDER_MISMATCH when a group was created or deleted meanwhile (reload), 409 "
                    + "CONCURRENT_MODIFICATION when the order or a group changed or the order was reset meanwhile; "
                    + "404 for an unknown store. Returns the order now in force.")
    public ProductGroupOrderResponse saveOrder(
            @Parameter(description = STORE_PARAMETER) @RequestParam(required = false) @Nullable Long storeId,
            @Valid @RequestBody ProductGroupOrderRequest request) {
        return mapper.toResponse(orders.save(storeId, mapper.toOrder(request)));
    }

    @DeleteMapping("/order")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "resetProductGroupOrder", summary = "Reset a store to the default order",
            description = "Deletes the store's own order. Takes no version on purpose: resetting is the explicit wish "
                    + "to discard the own order, whatever it holds now, and the store is locked meanwhile. 404 for "
                    + "an unknown store.")
    public void resetOrder(@Parameter(description = "The store.") @RequestParam long storeId) {
        orders.reset(storeId);
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "updateProductGroup", summary = "Replace name, description and active flag",
            description = "Deactivate a group in use instead of deleting it. 409 NAME_NOT_UNIQUE, "
                    + "CONCURRENT_MODIFICATION.")
    public ProductGroupResponse update(@PathVariable long id, @Valid @RequestBody ProductGroupUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(groups.update(id, version, mapper.toDraft(request)));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteProductGroup", summary = "Delete a product group that no product uses",
            description = "Its positions in the stores' own orders go with it. 409 PRODUCT_GROUP_IN_USE (deactivate "
                    + "it instead), 409 CONCURRENT_MODIFICATION.")
    public void delete(@PathVariable long id,
            @Parameter(description = MasterDataApi.VERSION_DESCRIPTION)
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        groups.delete(id, OptimisticLocking.requestedVersion(version, ifMatch));
    }
}
