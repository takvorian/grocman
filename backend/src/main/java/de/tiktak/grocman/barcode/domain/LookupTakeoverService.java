package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.barcode.domain.SearchResult.Hit;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.ProductBarcodeService;
import de.tiktak.grocman.masterdata.domain.ProductService;
import de.tiktak.grocman.masterdata.domain.ProductView;
import de.tiktak.grocman.masterdata.domain.ScannedCode;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Takes over from a suggestion what the client cannot send itself: the picture (FM-P-9) and the origin of the data
 * (D34 (b)). The product already exists and has the barcode; what the service said comes from the cache, or is asked
 * again. Runs outside any transaction until there is something to save.
 */
@Service
public class LookupTakeoverService {

    private final ProductBarcodeService barcodes;
    private final ProductService products;
    private final ProviderSearch services;
    private final LookupPictureService pictures;
    private final LookupSourceService sources;

    LookupTakeoverService(ProductBarcodeService barcodes, ProductService products, ProviderSearch services,
            LookupPictureService pictures, LookupSourceService sources) {
        this.barcodes = barcodes;
        this.products = products;
        this.services = services;
        this.pictures = pictures;
        this.sources = sources;
    }

    /** @throws BusinessRuleException 422 as {@link LookupPictureService#load} and {@link #recordSource} */
    public ProductView takePicture(long productId, long version, String entered) {
        ScannedCode code = barcodeOf(productId, entered);
        Hit hit = search(code);
        return sources.savePicture(productId, version, pictures.load(hit), code.text(), hit);
    }

    /**
     * @throws ValidationException 400 on {@code code} unless it is a barcode of the product that can be looked up
     * @throws BusinessRuleException 422 {@code LOOKUP_NOT_FOUND}
     */
    public List<LookupSourceView> recordSource(long productId, String entered) {
        ScannedCode code = barcodeOf(productId, entered);
        return sources.saveData(productId, code.text(), search(code));
    }

    private ScannedCode barcodeOf(long productId, String entered) {
        ScannedCode code = ScannedCode.of(BarcodeLookupService.CODE_FIELD, entered);
        products.requireExisting(productId);
        if (barcodes.findByCode(code.text()).filter(known -> known.product().id() == productId).isEmpty()) {
            throw invalid(ErrorCodes.FIELD_BARCODE_NOT_OF_PRODUCT);
        }
        if (!code.articleNumber()) {
            throw invalid(ErrorCodes.FIELD_BARCODE_NOT_SEARCHABLE);
        }
        return code;
    }

    private Hit search(ScannedCode code) {
        return services.search(code, false).hit()
                .orElseThrow(() -> new BusinessRuleException(ErrorCodes.LOOKUP_NOT_FOUND));
    }

    private static ValidationException invalid(String fieldCode) {
        return new ValidationException(new FieldViolation(BarcodeLookupService.CODE_FIELD, fieldCode));
    }
}
