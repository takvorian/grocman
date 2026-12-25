package de.tiktak.grocman.barcode.api;

import de.tiktak.grocman.barcode.domain.BarcodeLookupService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The suggestion for a new product from its barcode (FM-P-5, FM-BC, W05), for whoever may create products. */
@RestController
@RequestMapping("/api/v1/barcode-lookup")
@Tag(name = "barcode-lookup")
public class BarcodeLookupController {

    private final BarcodeLookupService lookups;
    private final LookupMapper mapper;

    public BarcodeLookupController(BarcodeLookupService lookups, LookupMapper mapper) {
        this.lookups = lookups;
        this.mapper = mapper;
    }

    @GetMapping("/{code}")
    @RequiresPermission(Permission.MASTERDATA_WRITE)
    @Operation(operationId = "lookUpBarcode", summary = "What is behind a barcode",
            description = "First the own products (KNOWN), then the active barcode services one after the other. "
                    + "Creates nothing. Can take as long as the time limits of the services together. Services that "
                    + "fail are part of the answer (attempts). 400 REQUIRED, BARCODE_INVALID or BARCODE_IS_LABEL on "
                    + "code for a text no barcode can be.")
    public LookupResponse lookUp(@PathVariable @Size(max = LookupApi.CODE_MAX_LENGTH) String code,
            @Parameter(description = "Search again: ask the services even if their answer is known.")
            @RequestParam(required = false) @Nullable Boolean refresh) {
        return mapper.toResponse(lookups.lookup(code, Boolean.TRUE.equals(refresh)));
    }
}
