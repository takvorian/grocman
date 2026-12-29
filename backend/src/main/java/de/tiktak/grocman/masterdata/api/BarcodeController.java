package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.masterdata.domain.ProductBarcodeService;
import de.tiktak.grocman.masterdata.domain.StockOfProducts;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** "What is this barcode?" for scanners and product fields (FM-P-5, A00.10, A01.4). */
@RestController
@RequestMapping(BarcodeController.PATH)
@Tag(name = "barcodes")
public class BarcodeController {

    static final String PATH = "/api/v1/barcodes";

    private final ProductBarcodeService barcodes;
    private final StockOfProducts stocks;
    private final BarcodeMapper mapper;

    public BarcodeController(ProductBarcodeService barcodes, StockOfProducts stocks, BarcodeMapper mapper) {
        this.barcodes = barcodes;
        this.stocks = stocks;
        this.mapper = mapper;
    }

    @GetMapping("/{code}")
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "findBarcode", summary = "The product and the content of the package with this barcode",
            description = "With STOCK_READ also what is in stock of the product. 404 BARCODE_NOT_FOUND when no "
                    + "product has it. An inactive product is found. A "
                    + "client checks the text against the rule of the parameter first and percent-encodes it (a full "
                    + "stop stays as it is). Other texts are no barcodes and may not even reach this operation: /, "
                    + "\\, ;, %, control characters, a lone full stop or an overlong text are answered by the web "
                    + "server with 400 or 414, without this code and partly without problem details. Those that do "
                    + "reach it are 404 BARCODE_NOT_FOUND too.")
    public BarcodeLookupResponse find(
            @Parameter(description = "The code as scanned or typed, percent-encoded. " + BarcodeCreateRequest.CODE_RULE)
            @PathVariable String code) {
        return barcodes.findByCode(code).map(found -> mapper.toResponse(found,
                        stocks.visibleStock(found.product().id()).orElse(null)))
                .orElseThrow(() -> new NotFoundException(ErrorCodes.BARCODE_NOT_FOUND));
    }
}
