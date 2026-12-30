package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.domain.ReadCommitted;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ProductBarcodeRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The barcodes of products (FM-P-4, W04.4, W05.3) and the search for a scanned code. A barcode keeps the conversion
 * "1 purchase unit = content" ({@link BarcodeConversions}) in the same transaction.
 *
 * <p>Every change locks the product first: its purchase unit cannot change and it cannot be deleted meanwhile. The
 * product as it is after waiting for that lock only shows in {@code READ_COMMITTED}; a caller with a transaction of its
 * own (bulk editing, imports) must start it with that isolation, in any other the changes refuse to run
 * ({@link ReadCommitted}). Such a caller changes its products in the order of their ids, or two of them can deadlock
 * (one then gets 409 {@code CONCURRENT_MODIFICATION}).
 */
@Service
public class ProductBarcodeService {

    /** The code is unique per key, so it sorts by the key (D11). */
    private static final Map<String, String> SORT_ALIASES = Map.of("barcode", "normalizedBarcode",
            "store", "store.normalizedName");

    private final ProductBarcodeRepository barcodes;
    private final ProductRepository products;
    private final ProductBarcodes rules;

    ProductBarcodeService(ProductBarcodeRepository barcodes, ProductRepository products, ProductBarcodes rules) {
        this.barcodes = barcodes;
        this.products = products;
        this.rules = rules;
    }

    /**
     * One page of the barcodes of a product; those without a value of the sort property come last.
     *
     * @throws NotFoundException 404 when the product does not exist
     */
    @Transactional(readOnly = true)
    public Page<BarcodeView> list(long productId, Pageable pageable) {
        if (!products.existsById(productId)) {
            throw NamedRecords.notFound();
        }
        return barcodes.findPageByProductId(productId, SortAliases.replaceNullsLast(pageable, SORT_ALIASES))
                .map(BarcodeView::of);
    }

    /** @throws NotFoundException 404 when the product has no such barcode */
    @Transactional(readOnly = true)
    public BarcodeView get(long productId, long id) {
        return BarcodeView.of(find(productId, id));
    }

    /**
     * What a scanned or typed code is (A00.10, FM-QR-2, FM-P-5). A code no barcode can have is simply not found.
     *
     * @return the barcode and its product, active or not; empty when no product has the code
     */
    @Transactional(readOnly = true)
    public Optional<BarcodeLookup> findByCode(String code) {
        return BarcodeCodes.isValid(code)
                ? barcodes.findByNormalizedBarcode(BarcodeCodes.key(code)).map(barcode ->
                        new BarcodeLookup(BarcodeView.of(barcode), ScannedProduct.of(barcode.getProduct())))
                : Optional.empty();
    }

    /**
     * Adds a barcode to a product.
     *
     * @throws NotFoundException 404 when the product does not exist
     * @throws ValidationException 400 with every violated rule
     * @throws ConflictException 409 {@code BARCODE_NOT_UNIQUE} on {@code barcode}, or {@code CONCURRENT_MODIFICATION}
     *     when the unit or the store was deleted meanwhile
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BarcodeView create(long productId, BarcodeDraft draft) {
        Product product = lockProduct(productId);
        return BarcodeView.of(rules.add(product, List.of(check(draft, null)), true).getFirst());
    }

    /**
     * Replaces every field of a barcode; it stays with its product.
     *
     * @throws NotFoundException 404 when the product has no such barcode
     * @throws ValidationException 400 with every violated rule
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} or as for {@link #create}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BarcodeView update(long productId, long id, long version, BarcodeDraft draft) {
        lockProduct(productId);
        ProductBarcode barcode = find(productId, id);
        OptimisticLocking.verify(version, barcode);
        return BarcodeView.of(rules.change(barcode, check(draft, barcode)));
    }

    /**
     * Deletes a barcode with its conversion.
     *
     * @throws NotFoundException 404 when the product has no such barcode
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(long productId, long id, long version) {
        lockProduct(productId);
        ProductBarcode barcode = find(productId, id);
        OptimisticLocking.verify(version, barcode);
        rules.delete(barcode);
    }

    private ProductBarcodes.Checked check(BarcodeDraft draft, @Nullable ProductBarcode current) {
        List<FieldViolation> violations = new ArrayList<>();
        ProductBarcodes.Checked checked = rules.check(draft, "", current, violations);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        rules.requireFree(List.of(checked), current == null ? null : current.getId());
        return checked;
    }

    private Product lockProduct(long productId) {
        ReadCommitted.require("Changing a barcode (FM-P-4)");
        return products.findLockedByIdIn(List.of(productId)).stream().findFirst()
                .orElseThrow(NamedRecords::notFound);
    }

    private ProductBarcode find(long productId, long id) {
        return barcodes.findByIdAndProductId(id, productId)
                .orElseThrow(NamedRecords::notFound);
    }
}
