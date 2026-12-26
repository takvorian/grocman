package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.masterdata.domain.BarcodeCodes;
import de.tiktak.grocman.masterdata.domain.ProductBarcodeService;
import de.tiktak.grocman.masterdata.domain.ProductLookup;
import java.util.OptionalLong;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Resolves any scanned code: a barcode or the QR code of a label (FM-QR-2, FM-QR-7, A00.10). */
@Service
public class ScanService {

    private final ProductBarcodeService barcodes;
    private final ProductLookup products;
    private final ObjectProvider<GrocyProductNumbers> grocyNumbers;

    ScanService(ProductBarcodeService barcodes, ProductLookup products,
            ObjectProvider<GrocyProductNumbers> grocyNumbers) {
        this.barcodes = barcodes;
        this.products = products;
        this.grocyNumbers = grocyNumbers;
    }

    /**
     * The product of the code, active or not.
     *
     * @throws NotFoundException 404 {@code LABEL_NOT_FOUND} for a label ({@code grocman:…}, {@code grcy:…}) that names
     *     no known product, {@code BARCODE_NOT_FOUND} for any other text no product has as barcode
     */
    @Transactional(readOnly = true)
    public ScannedCode resolve(String code) {
        if (BarcodeCodes.isOwnLabel(code)) {
            return LabelCodes.parse(code).map(this::productId).filter(OptionalLong::isPresent)
                    .flatMap(id -> products.findScanned(id.getAsLong()))
                    .map(product -> new ScannedCode(product, null))
                    .orElseThrow(() -> new NotFoundException(ErrorCodes.LABEL_NOT_FOUND));
        }
        return barcodes.findByCode(code).map(found -> new ScannedCode(found.product(), found.barcode()))
                .orElseThrow(() -> new NotFoundException(ErrorCodes.BARCODE_NOT_FOUND));
    }

    private OptionalLong productId(LabelCodes.ProductCode label) {
        if (!label.grocy()) {
            return OptionalLong.of(label.number());
        }
        GrocyProductNumbers numbers = grocyNumbers.getIfAvailable();
        return numbers == null ? OptionalLong.empty() : numbers.productId(label.number());
    }
}
