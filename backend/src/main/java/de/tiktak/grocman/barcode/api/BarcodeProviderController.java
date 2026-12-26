package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.barcode.domain.BarcodeProviderService;
import de.tiktak.grocman.barcode.domain.ProviderTestService;
import de.tiktak.grocman.barcode.domain.ProviderView;
import de.tiktak.grocman.common.api.PageResponse;
import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.masterdata.domain.RecordVersion;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.PageImpl;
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
 * Administration of the barcode services (FM-BC-6, W23.3). Their credentials are those of other systems, like the
 * secret settings, so tokens may change them too (D15 closes only what creates credentials of GrocMan).
 */
@RestController
@RequestMapping(BarcodeProviderController.PATH)
@Tag(name = "barcode-providers")
public class BarcodeProviderController {

    static final String PATH = "/api/v1/barcode-providers";
    private static final String RULES = "400 VALIDATION_FAILED names the fields: SERVICE_ADDRESS_INVALID, "
            + "BARCODE_PLACEHOLDER_MISSING, HEADER_NAME_INVALID, NOT_PRINTABLE_ASCII, JSON_PATH_INVALID, DUPLICATE, "
            + "REQUIRED. 409 NAME_NOT_UNIQUE.";

    private final BarcodeProviderService providers;
    private final ProviderTestService tests;
    private final BarcodeProviderMapper mapper;

    public BarcodeProviderController(BarcodeProviderService providers, ProviderTestService tests,
            BarcodeProviderMapper mapper) {
        this.providers = providers;
        this.tests = tests;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "listBarcodeProviders", summary = "The barcode services in the order they are asked",
            description = "Always all of them on one page.")
    public PageResponse<BarcodeProviderResponse> list() {
        return page(providers.list());
    }

    @GetMapping("/{id}")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "getBarcodeProvider", summary = "One barcode service")
    public BarcodeProviderResponse get(@PathVariable long id) {
        return mapper.toResponse(providers.get(id));
    }

    @PostMapping
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createBarcodeProvider", summary = "Add a configured barcode service, asked last",
            description = "Any service that answers a GET with JSON. " + RULES)
    public ResponseEntity<BarcodeProviderResponse> create(@Valid @RequestBody BarcodeProviderCreateRequest request) {
        ProviderView created = providers.create(mapper.toDraft(request));
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(mapper.toResponse(created));
    }

    @PutMapping("/order")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "reorderBarcodeProviders", summary = "Set the order in which the services are asked",
            description = "The list names every service exactly once with the version read. 400 DUPLICATE; 409 "
                    + "ORDER_MISMATCH when it does not name exactly the current services (reload), 409 "
                    + "CONCURRENT_MODIFICATION. Returns all services in the new order.")
    public PageResponse<BarcodeProviderResponse> reorder(@Valid @RequestBody BarcodeProviderOrderRequest request) {
        return page(providers.reorder(request.providers().stream()
                .map(entry -> new RecordVersion(entry.id(), entry.version())).toList()));
    }

    @PutMapping("/{id}")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "updateBarcodeProvider", summary = "Replace the settings of a barcode service",
            description = "Secrets that are not sent stay; SECRET_REENTER on them when the address leads to another "
                    + "server. PROVIDER_VALUE_FIXED on a value a shipped service does not let change. " + RULES
                    + " 409 CONCURRENT_MODIFICATION.")
    public BarcodeProviderResponse update(@PathVariable long id,
            @Valid @RequestBody BarcodeProviderUpdateRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        long version = OptimisticLocking.requestedVersion(request.version(), ifMatch);
        return mapper.toResponse(providers.update(id, version, mapper.toDraft(request)));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteBarcodeProvider", summary = "Delete a configured barcode service",
            description = "422 BARCODE_PROVIDER_NOT_DELETABLE for a shipped service: deactivate it instead. 409 "
                    + "CONCURRENT_MODIFICATION.")
    public void delete(@PathVariable long id,
            @Parameter(description = "The version read; alternatively as If-Match header.")
            @RequestParam(required = false) @Nullable Long version,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) @Nullable String ifMatch) {
        providers.delete(id, OptimisticLocking.requestedVersion(version, ifMatch));
    }

    @PostMapping("/{id}/test")
    @RequiresPermission(Permission.SETTINGS_ADMIN)
    @Operation(operationId = "testBarcodeProvider", summary = "Ask one service and show its raw answer",
            description = "With the stored settings, also when it is inactive; never from the cache. A failure of the "
                    + "service is part of the answer (result FAILED). 400 BARCODE_NOT_SEARCHABLE unless the barcode "
                    + "is an EAN-8, UPC-A, EAN-13 or GTIN-14 with the right check digit.")
    public ProviderTestResponse test(@PathVariable long id, @Valid @RequestBody ProviderTestRequest request) {
        return mapper.toResponse(tests.test(id, request.barcode()));
    }

    private PageResponse<BarcodeProviderResponse> page(List<ProviderView> all) {
        return PageResponse.of(new PageImpl<>(all), mapper::toResponse);
    }
}
