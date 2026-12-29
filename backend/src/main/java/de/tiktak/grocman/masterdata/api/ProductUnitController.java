package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.masterdata.domain.EnterableUnits;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The units a dialog offers for an amount of a product (FM-U-4, FM-U-5, W19). */
@RestController
@RequestMapping(ProductController.PATH)
@Tag(name = "products")
public class ProductUnitController {

    private final EnterableUnits units;
    private final UnitMapper mapper;

    public ProductUnitController(EnterableUnits units, UnitMapper mapper) {
        this.units = units;
        this.mapper = mapper;
    }

    @GetMapping("/{productId}/units")
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "listProductUnits", summary = "The units an amount of a product can be entered in",
            description = "Exactly those that convert into its stock unit, so that a booking never refuses one of them "
                    + "with CONVERSION_NOT_FOUND. The order: the stock unit, then the consume unit and the "
                    + "purchase unit as far as they convert, then all others by name. It proposes nothing for a "
                    + "booking type: the unit a dialog proposes comes from its preview. An inactive unit is "
                    + "among them only if the product uses it itself. Ask once per product and package, not per input. "
                    + "400 UNKNOWN_ID or BARCODE_NOT_OF_PRODUCT on productBarcodeId; 404 for an unknown product.")
    public List<UnitRef> units(@PathVariable long productId,
            @Parameter(description = "The barcode of the package the amount is of, as in the booking: that scanned, or "
                    + "that of the stock entry. Its content counts as well (FM-U-3). Absent: only what holds for "
                    + "every package.")
            @RequestParam(required = false) @Nullable Long productBarcodeId) {
        return units.of(productId, productBarcodeId).stream().map(mapper::toRef).toList();
    }
}
