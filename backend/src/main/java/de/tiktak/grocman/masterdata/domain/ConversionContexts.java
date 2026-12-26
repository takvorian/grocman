package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ProductBarcodeRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Builds the {@link ConversionContext} for a product and a barcode as a request names them (FM-U-3). */
@Service
public class ConversionContexts {

    /** Parameters naming the context. */
    public static final String PRODUCT_FIELD = "productId";
    public static final String BARCODE_FIELD = "barcode";

    private final ProductRepository products;
    private final ProductBarcodeRepository barcodes;

    ConversionContexts(ProductRepository products, ProductBarcodeRepository barcodes) {
        this.products = products;
        this.barcodes = barcodes;
    }

    /**
     * The context of a product and a barcode; without both only the global conversions count.
     *
     * @param barcode the code, any text; alone it implies its product
     * @throws ValidationException 400 {@code UNKNOWN_ID} on {@value #PRODUCT_FIELD}, {@code BARCODE_UNKNOWN} or
     *     {@code BARCODE_NOT_OF_PRODUCT} on {@value #BARCODE_FIELD}
     */
    @Transactional(readOnly = true)
    public ConversionContext find(@Nullable Long productId, @Nullable String barcode) {
        List<FieldViolation> violations = new ArrayList<>();
        Product product = productId == null ? null : products.findById(productId).orElse(null);
        if (productId != null && product == null) {
            violations.add(new FieldViolation(PRODUCT_FIELD, ErrorCodes.FIELD_UNKNOWN_ID));
        }
        ProductBarcode scanned = barcode == null || !BarcodeCodes.isValid(barcode) ? null
                : barcodes.findByNormalizedBarcode(BarcodeCodes.key(barcode)).orElse(null);
        if (barcode != null && scanned == null) {
            violations.add(new FieldViolation(BARCODE_FIELD, ErrorCodes.FIELD_BARCODE_UNKNOWN));
        } else if (scanned != null && product != null && !scanned.getProduct().equals(product)) {
            violations.add(new FieldViolation(BARCODE_FIELD, ErrorCodes.FIELD_BARCODE_NOT_OF_PRODUCT));
        }
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        if (scanned != null) {
            return of(scanned.getProduct(), scanned);
        }
        return product == null ? ConversionContext.global() : of(product, null);
    }

    /** The context of a product that is at hand, and of one of its barcodes if there is one. */
    static ConversionContext of(Product product, @Nullable ProductBarcode barcode) {
        return withBarcode(product, barcode == null ? null : barcode.getId());
    }

    /** The context of an amount of a product that belongs to the package of one of its barcodes, if there is one. */
    public static ConversionContext withBarcode(Product product, @Nullable Long barcodeId) {
        return barcodeId == null ? ConversionContext.forProduct(product.getId(), parentId(product))
                : ConversionContext.forBarcode(barcodeId, product.getId(), parentId(product));
    }

    private static @Nullable Long parentId(Product product) {
        return product.getParentProduct() == null ? null : product.getParentProduct().getId();
    }
}
