package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.domain.ReadCommitted;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ProductBarcodeRepository;
import de.tiktak.grocman.masterdata.persistence.ProductPriceRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.StoreRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Price entries of products (FM-PR-1, FM-PR-3, FM-PR-4, FM-PR-8): by hand, and recorded by other modules. They are read
 * by {@link PriceHistoryService}.
 *
 * <p>Every change locks the product first: it is not deleted meanwhile, and its stock unit, barcodes and conversions
 * stay while the price per stock unit is calculated. The product as it is after waiting for that lock only shows in
 * {@code READ_COMMITTED}; in any other isolation the changes refuse to run ({@link ReadCommitted}).
 *
 * <p>Inactive products have prices like active ones. Dishes have none: entries of a product that became a dish are
 * kept, but neither shown nor changed until it is a food again.
 */
@Service
public class ProductPriceService {

    static final String DATE_FIELD = "date";
    static final String STORE_FIELD = "storeId";
    static final String PRICE_FIELD = "packPrice";
    static final String UNIT_FIELD = "packUnitId";
    static final String BARCODE_FIELD = "productBarcodeId";
    /** The foreign keys to everything an entry refers to but its product and barcode, which are locked. */
    static final List<String> REFERENCE_FOREIGN_KEYS = List.of("fk_product_price_store", "fk_product_price_unit",
            "fk_product_price_pack_unit");

    private final ProductPriceRepository prices;
    private final ProductRepository products;
    private final ProductBarcodeRepository barcodes;
    private final StoreRepository stores;
    private final UnitRepository units;
    private final PriceConversions conversions;
    private final InstallationCalendar calendar;
    private final BarcodePrices barcodePrices;

    ProductPriceService(ProductPriceRepository prices, ProductRepository products, ProductBarcodeRepository barcodes,
            StoreRepository stores, UnitRepository units, PriceConversions conversions,
            InstallationCalendar calendar, BarcodePrices barcodePrices) {
        this.prices = prices;
        this.products = products;
        this.barcodes = barcodes;
        this.stores = stores;
        this.units = units;
        this.conversions = conversions;
        this.calendar = calendar;
        this.barcodePrices = barcodePrices;
    }

    /**
     * @throws NotFoundException 404 when the product has no such entry
     * @throws BusinessRuleException 422 {@code DISH_HAS_NO_PRICES}
     */
    @Transactional(readOnly = true)
    public ProductPriceView get(long productId, long id) {
        ProductPrice price = find(productId, id);
        requirePriced(price.getProduct());
        return ProductPriceView.of(price);
    }

    /**
     * Adds a price entered by hand (FM-PR-3).
     *
     * @throws NotFoundException 404 when the product does not exist
     * @throws ValidationException 400 with every violated rule
     * @throws BusinessRuleException 422 {@code DISH_HAS_NO_PRICES}, {@code CONVERSION_NOT_FOUND}
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION} when the unit or the
     *     store was deleted meanwhile
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProductPriceView create(long productId, PriceDraft draft) {
        Product product = lockProduct(productId);
        return ProductPriceView.of(add(product, PriceSource.MANUAL, draft, check(product, draft, null)));
    }

    /**
     * Records the price of a receipt or an import (FM-PR-3) in the transaction of the caller; the prices of a purchase
     * that is booked are recorded together by {@link PurchasePrices}. The transaction was started as
     * {@code READ_COMMITTED}. A caller that records prices of several products does so in the order of their ids, or
     * two of them can deadlock. Inactive stores and units and any date are accepted.
     *
     * <p>The draft refuses values that cannot be stored with an {@link IllegalArgumentException} ({@link PriceDraft}):
     * importers and receipts round and shorten before they build it.
     *
     * @throws IllegalArgumentException for {@link PriceSource#MANUAL}, see {@link #create}
     * @throws NotFoundException 404 when the product does not exist
     * @throws ValidationException 400 for a store, unit or barcode that does not exist, or a price per stock unit that
     *     cannot be stored; the fields are those of {@link #create}
     * @throws BusinessRuleException 422 {@code DISH_HAS_NO_PRICES}, {@code CONVERSION_NOT_FOUND}
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public ProductPriceView record(long productId, PriceSource source, PriceDraft draft) {
        if (source == PriceSource.MANUAL) {
            throw new IllegalArgumentException("Prices entered by hand are created, not recorded");
        }
        Product product = lockProduct(productId);
        List<FieldViolation> violations = new ArrayList<>();
        PriceReferences references = references(product, draft, null, true, violations);
        requireNone(violations);
        return ProductPriceView.of(add(product, source, draft, references));
    }

    /**
     * Changes an entry. Whatever its source it can be excluded as an outlier (FM-PR-4); the rest changes only for
     * prices entered by hand (FM-PR-3). Another amount, unit or barcode is another package: its content is converted
     * anew, into the present stock unit and with the present conversions. Any other change, also of the price, keeps
     * the content and its unit as they were recorded (FM-PR-8); values sent unchanged change nothing.
     *
     * @throws NotFoundException 404 when the product has no such entry
     * @throws ValidationException 400 with every violated rule
     * @throws BusinessRuleException 422 {@code PRICE_NOT_MANUAL}, or as for {@link #create}
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProductPriceView change(long productId, long id, long version, PriceChanges changes) {
        Product product = lockProduct(productId);
        ProductPrice price = find(productId, id);
        OptimisticLocking.verify(version, price);
        if (changes.concernObservation()) {
            requireManual(price);
            changeObservation(product, price, changes);
        }
        boolean wasExcluded = price.isExcluded();
        price.setExcluded(changes.excluded().orElse(wasExcluded));
        ProductPrice saved = save(price);
        if (saved.isExcluded() != wasExcluded) {
            followExclusion(saved);
        }
        return ProductPriceView.of(saved);
    }

    /** FM-PR-4, FM-P-4: an outlier is not the last price of its barcode either. */
    private void followExclusion(ProductPrice price) {
        if (price.isExcluded()) {
            barcodePrices.removed(List.of(price));
        } else {
            barcodePrices.added(List.of(price));
        }
    }

    /**
     * Deletes a price entered by hand (FM-PR-3).
     *
     * @throws NotFoundException 404 when the product has no such entry
     * @throws BusinessRuleException 422 {@code PRICE_NOT_MANUAL}: exclude it instead; {@code DISH_HAS_NO_PRICES}
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(long productId, long id, long version) {
        lockProduct(productId);
        ProductPrice price = find(productId, id);
        OptimisticLocking.verify(version, price);
        requireManual(price);
        prices.delete(price);
    }

    private void changeObservation(Product product, ProductPrice price, PriceChanges changes) {
        PriceDraft draft = changes.applyTo(price.toDraft());
        PriceReferences references = check(product, draft, price);
        price.changePrice(price.hasPackageOf(draft)
                ? requireStorable(conversions.perUnit(draft.packPrice(), price.getStockAmount(), price.getUnit()))
                : perStockUnit(product, draft, references));
        price.change(draft, references);
    }

    private ProductPrice add(Product product, PriceSource source, PriceDraft draft, PriceReferences references) {
        return save(new ProductPrice(product, source, draft, references,
                perStockUnit(product, draft, references)));
    }

    private StockUnitPrice perStockUnit(Product product, PriceDraft draft, PriceReferences references) {
        return requireStorable(conversions.perStockUnit(product, draft, references));
    }

    private static StockUnitPrice requireStorable(Optional<StockUnitPrice> price) {
        return price.orElseThrow(() -> new ValidationException(
                new FieldViolation(PRICE_FIELD, ErrorCodes.FIELD_PRICE_OUT_OF_RANGE)));
    }

    private ProductPrice save(ProductPrice price) {
        return ReferenceDeletions.translate(() -> prices.saveAndFlush(price), REFERENCE_FOREIGN_KEYS);
    }

    /** @param current the entry being changed, {@code null} for a new one; it keeps an inactive store or unit */
    private PriceReferences check(Product product, PriceDraft draft, @Nullable ProductPrice current) {
        List<FieldViolation> violations = new ArrayList<>();
        if (draft.date().isAfter(calendar.today())) {
            violations.add(new FieldViolation(DATE_FIELD, ErrorCodes.FIELD_DATE_IN_FUTURE));
        }
        PriceReferences found = references(product, draft, current, false, violations);
        requireNone(violations);
        return found;
    }

    /** The records the draft names; the result is only usable when nothing was added to {@code violations}. */
    private PriceReferences references(Product product, PriceDraft draft, @Nullable ProductPrice current,
            boolean acceptInactive, List<FieldViolation> violations) {
        return new PriceReferences(
                ProductReferenceFinder.find(STORE_FIELD, draft.storeId(), stores,
                        store -> acceptInactive || store.isActive(), current == null ? null : current.getStore(),
                        ErrorCodes.FIELD_UNKNOWN_ID, violations),
                ProductReferenceFinder.find(UNIT_FIELD, draft.packUnitId(), units,
                        unit -> acceptInactive || unit.isActive(), current == null ? null : current.getPackUnit(),
                        ErrorCodes.FIELD_UNIT_UNKNOWN, violations),
                barcode(product, draft.productBarcodeId(), violations));
    }

    private @Nullable ProductBarcode barcode(Product product, @Nullable Long id, List<FieldViolation> violations) {
        ProductBarcode barcode = ProductReferenceFinder.find(BARCODE_FIELD, id, barcodes, found -> true, null,
                ErrorCodes.FIELD_UNKNOWN_ID, violations);
        if (barcode != null && !barcode.getProduct().equals(product)) {
            violations.add(new FieldViolation(BARCODE_FIELD, ErrorCodes.FIELD_BARCODE_NOT_OF_PRODUCT));
        }
        return barcode;
    }

    private static void requireNone(List<FieldViolation> violations) {
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
    }

    private Product lockProduct(long productId) {
        ReadCommitted.require("Changing a price (FM-PR-3)");
        Product product = products.findLockedByIdIn(List.of(productId)).stream().findFirst()
                .orElseThrow(NamedRecords::notFound);
        requirePriced(product);
        return product;
    }

    /** FM-PR-8. */
    private static void requirePriced(Product product) {
        if (product.getKind() == ProductKind.DISH) {
            throw new BusinessRuleException(ErrorCodes.DISH_HAS_NO_PRICES);
        }
    }

    private static void requireManual(ProductPrice price) {
        if (price.getSource() != PriceSource.MANUAL) {
            throw new BusinessRuleException(ErrorCodes.PRICE_NOT_MANUAL);
        }
    }

    private ProductPrice find(long productId, long id) {
        return prices.findByIdAndProductId(id, productId).orElseThrow(NamedRecords::notFound);
    }
}
