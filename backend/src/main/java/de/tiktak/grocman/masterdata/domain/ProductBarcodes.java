package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.persistence.ProductBarcodeRepository;
import de.tiktak.grocman.masterdata.persistence.ProductPriceRepository;
import de.tiktak.grocman.masterdata.persistence.StoreRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The rules and the saving of barcodes (FM-P-4), shared by {@link ProductBarcodeService} (one barcode) and
 * {@link ProductService} (barcodes of a new product, a changed product, a deleted product). Runs in the
 * transaction of the caller, which holds the lock of the product (a new product needs none).
 */
@Component
class ProductBarcodes {

    /** Field of a creation of a product naming its barcodes. */
    static final String BARCODES_FIELD = "barcodes";
    static final String BARCODE_CONSTRAINT = "uk_product_barcode_normalized_barcode";
    /** The foreign keys to everything a barcode refers to; its product is locked. */
    static final List<String> REFERENCE_FOREIGN_KEYS = List.of("fk_product_barcode_unit", "fk_product_barcode_store");
    private static final String BARCODE_FIELD = "barcode";
    private static final String AMOUNT_FIELD = "amount";
    private static final String UNIT_FIELD = "unitId";
    private static final String STORE_FIELD = "storeId";

    private final ProductBarcodeRepository barcodes;
    private final UnitRepository units;
    private final StoreRepository stores;
    private final BarcodeConversions conversions;
    private final ProductPriceRepository prices;
    private final InstallationCalendar calendar;

    ProductBarcodes(ProductBarcodeRepository barcodes, UnitRepository units, StoreRepository stores,
            BarcodeConversions conversions, ProductPriceRepository prices, InstallationCalendar calendar) {
        this.barcodes = barcodes;
        this.units = units;
        this.stores = stores;
        this.conversions = conversions;
        this.prices = prices;
        this.calendar = calendar;
    }

    /**
     * A draft with the records it names; only usable when its check reported no violation.
     *
     * @param prefix what stands before the names of its fields in the request, e.g. {@code barcodes[2].}
     */
    record Checked(BarcodeDraft draft, String prefix, @Nullable Unit unit, @Nullable Store store) {

        private String codeField() {
            return prefix + BARCODE_FIELD;
        }

        private String key() {
            return BarcodeCodes.key(draft.barcode());
        }
    }

    /** Checks the barcodes of a new product, also against each other. */
    List<Checked> checkNew(List<BarcodeDraft> drafts, List<FieldViolation> violations) {
        List<Checked> checked = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (int index = 0; index < drafts.size(); index++) {
            Checked next = check(drafts.get(index), BARCODES_FIELD + "[" + index + "].", null, violations);
            if (!next.key().isEmpty() && !keys.add(next.key())) {
                violations.add(new FieldViolation(next.codeField(), ErrorCodes.FIELD_DUPLICATE));
            }
            checked.add(next);
        }
        return checked;
    }

    /**
     * Checks everything but the uniqueness.
     *
     * @param current the barcode being changed, {@code null} for a new one; it keeps an inactive unit or store
     */
    Checked check(BarcodeDraft draft, String prefix, @Nullable ProductBarcode current,
            List<FieldViolation> violations) {
        BarcodeCodes.violation(prefix + BARCODE_FIELD, draft.barcode()).ifPresent(violations::add);
        if (draft.amount() == null && draft.unitId() != null) {
            violations.add(new FieldViolation(prefix + AMOUNT_FIELD, ErrorCodes.FIELD_CONTENT_INCOMPLETE));
        }
        if (draft.amount() != null && draft.unitId() == null) {
            violations.add(new FieldViolation(prefix + UNIT_FIELD, ErrorCodes.FIELD_CONTENT_INCOMPLETE));
        }
        return new Checked(draft, prefix, unit(draft.unitId(), prefix, current, violations),
                store(draft.storeId(), prefix, current, violations));
    }

    /**
     * FM-P-4: a code belongs to one product and stands there once.
     *
     * @param ownId the barcode being changed, {@code null} for new ones
     * @throws ConflictException 409 {@code BARCODE_NOT_UNIQUE} on every field with a code that exists
     */
    void requireFree(List<Checked> checked, @Nullable Long ownId) {
        if (checked.isEmpty()) {
            return;
        }
        Map<String, Long> taken = barcodes.findByNormalizedBarcodeIn(checked.stream().map(Checked::key).toList())
                .stream().collect(Collectors.toMap(ProductBarcode::getNormalizedBarcode, ProductBarcode::getId));
        List<FieldViolation> conflicts = checked.stream()
                .filter(next -> taken.containsKey(next.key()) && !Objects.equals(taken.get(next.key()), ownId))
                .map(next -> new FieldViolation(next.codeField(), ErrorCodes.FIELD_BARCODE_NOT_UNIQUE)).toList();
        if (!conflicts.isEmpty()) {
            throw ConflictException.onFields(ErrorCodes.BARCODE_NOT_UNIQUE, conflicts);
        }
    }

    /**
     * Saves new barcodes of {@code product} with their conversions.
     *
     * @param claimingCodes {@code false}: for a preview, {@link ProductBarcode#claimNoCode}
     */
    List<ProductBarcode> add(Product product, List<Checked> checked, boolean claimingCodes) {
        List<ProductBarcode> added = new ArrayList<>();
        for (Checked next : checked) {
            ProductBarcode barcode = new ProductBarcode(product, next.draft(), next.unit(), next.store(),
                    calendar.today());
            if (!claimingCodes) {
                barcode.claimNoCode();
            }
            added.add(saveAndFlush(barcode, next));
        }
        updateConversions(added);
        return added;
    }

    /** Replaces a barcode and its conversion. */
    ProductBarcode change(ProductBarcode barcode, Checked checked) {
        barcode.change(checked.draft(), checked.unit(), checked.store(), calendar.today(),
                prices.findLastIdOfBarcode(barcode.getId()));
        ProductBarcode saved = saveAndFlush(barcode, checked);
        updateConversions(List.of(saved));
        return saved;
    }

    /**
     * Saves new and changed barcodes together, whose codes are free, and their conversions.
     *
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when one of the codes was taken meanwhile, or a
     *     unit or store deleted
     */
    void saveAll(List<ProductBarcode> changed) {
        ReferenceDeletions.translate(() -> UniqueViolations.translate(() -> barcodes.saveAllAndFlush(changed),
                BARCODE_CONSTRAINT, () -> new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION)),
                REFERENCE_FOREIGN_KEYS);
        updateConversions(changed);
    }

    /** The products were saved: the conversions of their barcodes follow their units and the kinds of these. */
    void productsChanged(Collection<Product> products) {
        updateConversions(barcodes.findByProductIdIn(products.stream().map(Product::getId).toList()));
    }

    /** Deletes a barcode with its conversion; the prices of the package stay without it (FM-PR-8). */
    void delete(ProductBarcode barcode) {
        prices.findByProductBarcodeId(barcode.getId()).forEach(ProductPrice::forgetBarcode);
        conversions.remove(List.of(barcode));
        barcodes.delete(barcode);
        barcodes.flush();
    }

    /** Deletes the barcodes of a product that is about to be deleted, with their conversions; the caller flushes. */
    void deleteOf(Product product) {
        List<ProductBarcode> all = barcodes.findByProductId(product.getId());
        conversions.remove(all);
        barcodes.deleteAll(all);
    }

    private void updateConversions(List<ProductBarcode> changed) {
        ReferenceDeletions.translate(() -> {
            conversions.update(changed);
            barcodes.flush();
            return changed;
        }, UnitConversionService.REFERENCE_FOREIGN_KEYS);
    }

    /** Saves; a race that only the unique constraint catches gets the code of the check before it. */
    private ProductBarcode saveAndFlush(ProductBarcode barcode, Checked checked) {
        return ReferenceDeletions.translate(() -> UniqueViolations.translate(() -> barcodes.saveAndFlush(barcode),
                BARCODE_CONSTRAINT, () -> ConflictException.onField(checked.codeField(),
                        ErrorCodes.BARCODE_NOT_UNIQUE)), REFERENCE_FOREIGN_KEYS);
    }

    private @Nullable Unit unit(@Nullable Long id, String prefix, @Nullable ProductBarcode current,
            List<FieldViolation> violations) {
        return ProductReferenceFinder.find(prefix + UNIT_FIELD, id, units, Unit::isActive,
                current == null ? null : current.getUnit(), ErrorCodes.FIELD_UNIT_UNKNOWN, violations);
    }

    private @Nullable Store store(@Nullable Long id, String prefix, @Nullable ProductBarcode current,
            List<FieldViolation> violations) {
        return ProductReferenceFinder.find(prefix + STORE_FIELD, id, stores, Store::isActive,
                current == null ? null : current.getStore(), ErrorCodes.FIELD_UNKNOWN_ID, violations);
    }
}
