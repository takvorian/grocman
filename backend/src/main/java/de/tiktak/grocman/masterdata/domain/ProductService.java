package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * Products (FM-P, W04 to W06). Uploads of pictures come through {@link ProductPictureService}. Who uses a product
 * (stock, bookings, recipes, shopping) reports it with a {@link RecordUseCounter} for one of the {@code PRODUCT_…}
 * uses of {@link RecordUse} and a foreign key to {@code product(id)}.
 *
 * <p>Barcodes ({@link ProductBarcodeService}), conversions, state transitions ({@link ProductTransitionService}) and
 * prices ({@link ProductPriceService}) belong to the product and are deleted with it; they are no use that keeps it
 * (FM-P-8 names stock, bookings, recipes and shopping). Every save of a product brings the conversions of its barcodes
 * in line with its units (FM-P-4, {@link BarcodeConversions}).
 *
 * <p>Changes lock the product (and its parent, in the order of the ids) and run in {@code READ_COMMITTED}: the check of
 * the one-level hierarchy (FM-P-2) and the barcodes to change or delete must show what another transaction committed
 * while this one waited for its lock. A caller with a transaction of its own must start it with
 * that isolation; in any other the changes refuse to run ({@link ProductRules#lock}).
 *
 * <p>{@link ProductBulkService} changes many products at once by the same rules ({@link ProductRules}).
 */
@Service
public class ProductService {

    static final String LABEL_TEXT_FIELD = "labelText";
    static final String MIN_STOCK_FIELD = "minStockAmount";
    /** Foreign key of a product's tag to its key (FM-K-4). */
    static final String TAG_FOREIGN_KEY = "fk_product_key_booking_key";
    static final String NAME_CONSTRAINT = "uk_product_normalized_name";
    /** The foreign keys to everything a product refers to. */
    static final List<String> REFERENCE_FOREIGN_KEYS = List.of(TAG_FOREIGN_KEY, "fk_product_product_group",
            "fk_product_parent_product", "fk_product_stock_unit", "fk_product_purchase_unit",
            "fk_product_consume_unit", "fk_product_container_type", "fk_product_default_location",
            "fk_product_consume_location", "fk_product_default_store", "fk_product_nutrition_ref_unit");
    private final ProductRepository products;
    private final ProductRules rules;
    private final ProductViews views;
    private final ProductDefaults defaults;
    private final ProductQuery query;
    private final FileService files;
    private final RecordUses uses;
    private final ProductBarcodes barcodes;
    private final ProductBelongings belongings;
    private final InitialStocks initialStocks;
    private final EnterableUnits enterableUnits;

    ProductService(ProductRepository products, ProductRules rules, ProductViews views, ProductDefaults defaults,
            ProductQuery query, FileService files, RecordUses uses, ProductBarcodes barcodes,
            ProductBelongings belongings, InitialStocks initialStocks, EnterableUnits enterableUnits) {
        this.products = products;
        this.rules = rules;
        this.views = views;
        this.defaults = defaults;
        this.query = query;
        this.files = files;
        this.uses = uses;
        this.barcodes = barcodes;
        this.belongings = belongings;
        this.initialStocks = initialStocks;
        this.enterableUnits = enterableUnits;
    }

    /** One page of products, active or not (FM-P-8: selection lists filter by active); without nutrition warnings. */
    @Transactional(readOnly = true)
    public Page<ProductView> list(ProductFilter filter, Pageable pageable) {
        Page<Product> page = query.find(filter, pageable);
        Map<Long, ProductView> found = views.views(page.getContent());
        return page.map(product -> found.get(product.getId()));
    }

    /** @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product does not exist */
    @Transactional(readOnly = true)
    public ProductView get(long id) {
        return views.view(NamedRecords.find(products, id));
    }

    /** @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product does not exist */
    @Transactional(readOnly = true)
    public void requireExisting(long id) {
        if (!products.existsById(id)) {
            throw NamedRecords.notFound();
        }
    }

    /** Creates a product without barcodes, see {@link #create(ProductDraft, List, InitialStock, boolean)}. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProductView create(ProductDraft entered, boolean useDefaults) {
        return create(entered, List.of(), null, useDefaults).product();
    }

    /**
     * Creates a product without picture (FM-P-1), with its barcodes (FM-P-4, W05.3) and its initial stock (FM-P-6), all
     * or nothing. The name is unique, so a request sent again books nothing while a product has that name.
     *
     * @param newBarcodes violations are reported on {@code barcodes[i].…}
     * @param stock {@code null}: none; without lines its booking is {@code NOT_APPLICABLE}; violations are
     *     reported on {@code initialStock[i].…}, those that need the saved product (missing values, amounts that do
     *     not convert) once nothing else is wrong
     * @param useDefaults whether a missing stock unit and default location come from the settings
     *     ({@link ProductSettings})
     * @throws ValidationException 400 with every violated rule
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE}, {@code BARCODE_NOT_UNIQUE}, or
     *     {@code CONCURRENT_MODIFICATION} when a record the product or a barcode refers to was deleted meanwhile
     * @throws org.springframework.security.access.AccessDeniedException 403 for stock without {@code STOCK_BOOK}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CreatedProduct create(ProductDraft entered, List<BarcodeDraft> newBarcodes, @Nullable InitialStock stock,
            boolean useDefaults) {
        Stored stored = store(entered, newBarcodes, stock, useDefaults, true);
        BookedInitialStock booked = stock == null ? null
                : initialStocks.book(stored.product(), stored.barcodes(), stock);
        return new CreatedProduct(views.view(stored.product()), booked);
    }

    /**
     * What {@link #create} would create now (W05.4): the proposals of its initial stock and the units an amount could
     * be entered in. The product is saved with its barcodes and their conversions, by the very steps of a creation, and
     * taken back with the transaction; nothing is booked. Name and codes are only read: what is saved claims neither
     * of them, so no creation waits for a preview of the same name or code or is refused because of it.
     *
     * <p>It refuses what a creation refuses, but for what the preview of a purchase shows instead: a missing key, a
     * missing confirmation for the freezer, what is still missing in a line, and the stock unit where the purchase unit
     * does not convert. It always has a transaction of its own, so that it takes back nothing else.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProductPreview preview(ProductDraft entered, List<BarcodeDraft> newBarcodes, @Nullable InitialStock stock,
            boolean useDefaults) {
        TransactionStatus transaction = TransactionAspectSupport.currentTransactionStatus();
        if (!transaction.isNewTransaction()) {
            throw new IllegalStateException("A preview of a product takes its transaction back");
        }
        Stored stored = store(entered, newBarcodes, stock, useDefaults, false);
        InitialStockPreview initialStock = stock == null ? null
                : initialStocks.preview(stored.product(), stored.barcodes(), stock);
        List<@Nullable ProductBarcode> packages = new ArrayList<>(stored.barcodes());
        packages.addFirst(null);
        List<List<UnitSummary>> units = enterableUnits.ofEach(stored.product(), packages);
        List<ProductPreview.PackageUnits> ofBarcodes = IntStream.range(0, stored.barcodes().size())
                .mapToObj(index -> new ProductPreview.PackageUnits(stored.barcodes().get(index).getBarcode(),
                        units.get(index + 1))).toList();
        transaction.setRollbackOnly();
        return new ProductPreview(units.getFirst(), ofBarcodes, initialStock);
    }

    /** A new product with its barcodes, saved. */
    private record Stored(Product product, List<ProductBarcode> barcodes) {
    }

    /** @param booking {@code false}: for a preview, which locks and claims nothing */
    private Stored store(ProductDraft entered, List<BarcodeDraft> newBarcodes, @Nullable InitialStock stock,
            boolean useDefaults, boolean booking) {
        if (stock != null) {
            initialStocks.requirePermission(stock);
        }
        ProductDraft draft = useDefaults ? entered.withLinks(defaults.applyTo(entered.links())) : entered;
        if (booking) {
            lockHierarchy(draft.links().parentProductId(), null);
        }
        List<FieldViolation> violations = new ArrayList<>();
        List<ProductBarcodes.Checked> checkedBarcodes = barcodes.checkNew(newBarcodes, violations);
        NamedRecords.requireValidUniqueName(products, draft.name(), null);
        ProductReferences found = rules.check(draft, null, violations).references();
        if (stock != null) {
            initialStocks.check(draft, found, newBarcodes, stock, booking, violations);
        }
        requireNone(violations);
        barcodes.requireFree(checkedBarcodes, null);
        Product created = new Product(draft, found);
        if (!booking) {
            created.claimNoName();
        }
        Product product = save(created);
        return new Stored(product, barcodes.add(product, checkedBarcodes, booking));
    }

    /**
     * Replaces every field but the picture (W04.2). Deactivating is how a product in use is retired (FM-P-8).
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product does not exist
     * @throws ValidationException 400 with every violated rule
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} (also when a record the product refers to was
     *     deleted meanwhile), {@code NAME_NOT_UNIQUE}
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code STOCK_UNIT_NOT_CONVERTIBLE},
     *     {@code STOCK_UNIT_OUT_OF_RANGE} or {@code PACKAGE_UNIT_REQUIRED} for another stock unit (FM-U-6,
     *     {@link StockUnitChanges}), {@code PACKAGE_CONTENT_IN_USE} for another purchase unit (FM-P-4,
     *     {@link PackageContents})
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProductView update(long id, long version, ProductDraft draft) {
        lockHierarchy(draft.links().parentProductId(), id);
        Product product = NamedRecords.find(products, id);
        OptimisticLocking.verify(version, product);
        NamedRecords.requireValidUniqueName(products, draft.name(), id);
        List<FieldViolation> violations = new ArrayList<>();
        ProductRules.Checked checked = rules.check(draft, product, violations);
        requireNone(violations);
        product.change(draft, checked.references());
        Product saved = save(product);
        checked.stock().run();
        barcodes.productsChanged(List.of(saved));
        return views.view(saved);
    }

    /**
     * Deletes a product that nothing uses, with its tags, picture, barcodes, conversions, state transitions and
     * prices (FM-P-8, {@link ProductBelongings}).
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product does not exist
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}, or
     *     {@code PRODUCT_IN_USE}: deactivate it instead
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(long id, long version) {
        rules.lock(List.of(id));
        Product product = NamedRecords.find(products, id);
        OptimisticLocking.verify(version, product);
        NamedRecords.requireUnused(uses.count(RecordKind.PRODUCT, id), ErrorCodes.PRODUCT_IN_USE);
        Long picture = product.getPictureFileId();
        belongings.deleteOf(product);
        NamedRecords.deleteAndFlush(products, product, ErrorCodes.PRODUCT_IN_USE);
        if (picture != null) {
            files.delete(picture);
        }
    }

    /**
     * Stores a picture prepared by {@link ProductPictureService#prepare} and deletes the one it replaces, in one
     * transaction (FM-P-9).
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product does not exist
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public ProductView attachPicture(long id, long version, PreparedPicture picture) {
        Product product = NamedRecords.find(products, id);
        OptimisticLocking.verify(version, product);
        return replacePicture(product, files.store(picture.fileName(), picture.content()).id());
    }

    /**
     * Removes the picture. Without one nothing changes.
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product does not exist
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional
    public ProductView removePicture(long id, long version) {
        Product product = NamedRecords.find(products, id);
        OptimisticLocking.verify(version, product);
        return replacePicture(product, null);
    }

    /** Saves; a referenced record deleted since the check asks for a retry, which then names the field. */
    private Product save(Product product) {
        return ReferenceDeletions.translate(() -> NamedRecords.saveAndFlush(products, product, NAME_CONSTRAINT),
                REFERENCE_FOREIGN_KEYS);
    }

    private ProductView replacePicture(Product product, @Nullable Long picture) {
        Long previous = product.getPictureFileId();
        product.setPictureFileId(picture);
        Product saved = products.saveAndFlush(product);
        if (previous != null) {
            files.delete(previous);
        }
        return views.view(saved);
    }

    /**
     * FM-P-2: locks the parent and the product before anything is read, in the order of their ids. Two requests that
     * would build a second level together (A below B, B below C) both need the row of B and run one after the other;
     * so do a change of the purchase unit and a change of a barcode (FM-P-4).
     */
    private void lockHierarchy(@Nullable Long parentId, @Nullable Long ownId) {
        rules.lock(Stream.of(parentId, ownId).filter(Objects::nonNull).toList());
    }

    /** Every violated rule is reported together, after the name, which is checked first. */
    private static void requireNone(List<FieldViolation> violations) {
        if (!violations.isEmpty()) {
            throw ProductRules.refusal(violations);
        }
    }
}
