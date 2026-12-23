package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.masterdata.domain.ConversionContexts;
import de.tiktak.grocman.masterdata.domain.NutritionQuery;
import de.tiktak.grocman.masterdata.domain.NutritionService;
import de.tiktak.grocman.masterdata.domain.ProductService;
import de.tiktak.grocman.masterdata.domain.UnitReference;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The nutrition values of an amount of a product (FM-NU-5, W04.2). */
@RestController
@RequestMapping(ProductController.PATH)
@Tag(name = "products")
public class ProductNutritionController {

    private static final String UNIT_FIELD = "unit";

    private final ProductService products;
    private final NutritionService nutrition;
    private final ConversionContexts contexts;
    private final UnitService units;
    private final NutritionMapper mapper;

    public ProductNutritionController(ProductService products, NutritionService nutrition, ConversionContexts contexts,
            UnitService units, NutritionMapper mapper) {
        this.products = products;
        this.nutrition = nutrition;
        this.contexts = contexts;
        this.units = units;
        this.mapper = mapper;
    }

    @GetMapping("/{id}/nutrition")
    @RequiresPermission(Permission.MASTERDATA_READ)
    @Operation(operationId = "getProductNutrition", summary = "The nutrition values of an amount of a product",
            description = "FM-NU-5: the amount is converted into the reference unit of the nutrition values. When that "
                    + "is impossible the answer is 200 with computable false and the reason. 400 UNIT_UNKNOWN on "
                    + "unit, BARCODE_UNKNOWN or BARCODE_NOT_OF_PRODUCT on barcode; 404 for an unknown product.")
    public NutritionOfAmountResponse nutrition(@PathVariable long id,
            @Parameter(description = "The amount in the unit; at most 11 digits before and 4 after the decimal point.")
            @RequestParam @PositiveOrZero @Amount BigDecimal amount,
            @Parameter(description = "The unit of the amount: its id (digits only) or its abbreviation.")
            @RequestParam String unit,
            @Parameter(description = "The code of the package the amount is of: its content counts (FM-U-3).")
            @RequestParam(required = false) @Nullable String barcode) {
        products.requireExisting(id);
        UnitSummary named = units.requireReferenced(new UnitReference(UNIT_FIELD, unit));
        return mapper.toResponse(amount, named, nutrition.ofAmounts(id,
                List.of(new NutritionQuery(amount, named.id())), contexts.find(id, barcode)).getFirst());
    }
}
