package de.tiktak.grocman.label.api;

import de.tiktak.grocman.label.domain.ScanService;
import de.tiktak.grocman.label.domain.ScannedCode;
import de.tiktak.grocman.masterdata.domain.StockOfProducts;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** "What is this code?" for every scanner and product field (FM-QR-2, A00.10, W00.4). */
@RestController
@Tag(name = "labels")
public class ScanController {

    private final ScanService scans;
    private final StockOfProducts stocks;
    private final ScanMapper mapper;

    public ScanController(ScanService scans, StockOfProducts stocks, ScanMapper mapper) {
        this.scans = scans;
        this.stocks = stocks;
        this.mapper = mapper;
    }

    @GetMapping("/api/v1/scan")
    @RequiresPermission({Permission.MASTERDATA_READ, Permission.STOCK_READ})
    @Operation(operationId = "resolveScan", summary = "What a scanned code stands for (FM-QR-2, FM-QR-7)",
            description = "A barcode gives its product and package, as GET /barcodes/{code} does; the QR code of a "
                    + "label (grocman:p:<id>, grcy:p:<number> of an imported product) gives its product without "
                    + "package. With STOCK_READ it also says what is in stock of the product. White space "
                    + "and case do not matter; an inactive product is found. 404 "
                    + "BARCODE_NOT_FOUND: no label and no product's barcode, a new product can be offered if the text "
                    + "can be a barcode (rule of POST /products/{id}/barcodes); 404 LABEL_NOT_FOUND: a label "
                    + "(grocman:…, grcy:…) that names nothing known here. Codes of other records may be added: the "
                    + "answer then has another property in place of product, and a client that knows none of those "
                    + "present treats the code as an unknown label.")
    public ScanResponse resolve(@Parameter(description = "The code as scanned or typed.") @RequestParam String code) {
        ScannedCode scanned = scans.resolve(code);
        return mapper.toResponse(scanned, stocks.visibleStock(scanned.product().id()).orElse(null));
    }
}
