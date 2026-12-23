package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.domain.ReadCommitted;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.ProductSpecifications;
import de.tiktak.grocman.masterdata.persistence.UnitConversionRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Products (FM-P, W04 to W06). Uploads of pictures come through {@link ProductPictureService}. Who uses a product
 * (stock, bookings, recipes, shopping) reports it with a {@link RecordUseCounter} for one of the {@code PRODUCT_…}
 * uses of {@link RecordUse} and a foreign key to {@code product(id)}.
 *
 * <p>Barcodes ({@link ProductBarcodeService}) and conversions belong to the product and are deleted with it; they are no
 * use that keeps it (FM-P-8 names stock, bookings, recipes and shopping). A changed purchase unit changes the
 * conversions of its barcodes (FM-P-4).
 *
 * <p>Changes lock the product (and its parent, in the order of the ids) and run in {@code READ_COMMITTED}: the check of
 * the one-level hierarchy (FM-P-2) and the barcodes to change or delete must show what another transaction committed
 * while this one waited for its lock. A caller with a transaction of its own must start it with
 * that isolation; in any other the changes refuse to run ({@link ReadCommitted}).
 */
@Service
public class ProductService {

    static final String LABEL_TEXT_FIELD = "labelText";
    static final String MIN_STOCK_FIELD = "minStockAmount";
    /** Foreign key of a product's tag to its key (FM-K-4). */
    static final String TAG_FOREIGN_KEY = "fk_product_key_booking_key";
    private static final String NAME_CONSTRAINT = "uk_product_normalized_name";
    /** The foreign keys to everything a product refers to. */
    static final List<String> REFERENCE_FOREIGN_KEYS = List.of(TAG_FOREIGN_KEY, "fk_product_product_group",
            "fk_product_parent_product", "fk_product_stock_unit", "fk_product_purchase_unit",
            "fk_product_consume_unit", "fk_product_container_type", "fk_product_default_location",
            "fk_product_consume_location", "fk_product_default_store", "fk_product_nutrition_ref_unit");
    /**
     * Sort properties of the API that are not attributes: names sort by comparison key (D11), and products without a
     * value come last on every database.
     */
    private static final Map<String, String> SORT_ALIASES = Map.of(
            "name", "normalizedName",
            "productGroup", "productGroup.normalizedName",
            "defaultLocation", "defaultLocation.normalizedName",
            "defaultStore", "defaultStore.normalizedName",
            "stockTracked", "behaviour.stockTracked",
            "minStockAmount", "amounts.minStockAmount");

    private final ProductRepository products;
    private final ProductReferenceFinder references;
    private final ProductDefaults defaults;
    private final NutritionCheck nutritionCheck;
    private final BookingKeyService keys;
    private final FileService files;
    private final RecordUses uses;
    private final ProductBarcodes barcodes;
    private final UnitConversionRepository conversions;

    ProductService(ProductRepository products, ProductReferenceFinder references, ProductDefaults defaults,
            NutritionCheck nutritionCheck, BookingKeyService keys, FileService files, RecordUses uses,
            ProductBarcodes barcodes, UnitConversionRepository conversions) {
        this.products = products;
        this.references = references;
        this.defaults = defaults;
        this.nutritionCheck = nutritionCheck;
        this.keys = keys;
        this.files = files;
        this.uses = uses;
        this.barcodes = barcodes;
        this.conversions = conversions;
    }

    /** One page of products, active or not (FM-P-8: selection lists filter by active); without nutrition warnings. */
    @Transactional(readOnly = true)
    public Page<ProductView> list(ProductFilter filter, Pageable pageable) {
        Page<Product> page = products.findAll(ProductSpecifications.matching(filter),
                SortAliases.replaceNullsLast(pageable, SORT_ALIASES));
        Map<Long, UseCounts> counts = uses.count(RecordKind.PRODUCT, page.map(Product::getId).getContent());
        Map<Long, KeyTag> tags = tags(page.stream().flatMap(product -> product.getKeyIds().stream())
                .collect(Collectors.toSet()));
        return page.map(product -> ProductView.of(product, nutrition(product, null), tags,
                counts.get(product.getId())));
    }

    /** @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product does not exist */
    @Transactional(readOnly = true)
    public ProductView get(long id) {
        return view(NamedRecords.find(products, id));
    }

    /** @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product does not exist */
    @Transactional(readOnly = true)
    public void requireExisting(long id) {
        if (!products.existsById(id)) {
            throw NamedRecords.notFound();
        }
    }

    /** Creates a product without barcodes, see {@link #create(ProductDraft, List, boolean)}. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProductView create(ProductDraft entered, boolean useDefaults) {
        return create(entered, List.of(), useDefaults);
    }

    /**
     * Creates a product without picture (FM-P-1), with its barcodes (FM-P-4, W05.3).
     *
     * @param newBarcodes violations are reported on {@code barcodes[i].…}
     * @param useDefaults whether a missing stock unit and default location come from the settings
     *     ({@link ProductSettings})
     * @throws ValidationException 400 with every violated rule
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE}, {@code BARCODE_NOT_UNIQUE}, or
     *     {@code CONCURRENT_MODIFICATION} when a record the product or a barcode refers to was deleted meanwhile
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProductView create(ProductDraft entered, List<BarcodeDraft> newBarcodes, boolean useDefaults) {
        ProductDraft draft = useDefaults ? entered.withLinks(defaults.applyTo(entered.links())) : entered;
        lockHierarchy(draft.links().parentProductId(), null);
        List<FieldViolation> violations = new ArrayList<>();
        List<ProductBarcodes.Checked> checkedBarcodes = barcodes.checkNew(newBarcodes, violations);
        ProductReferences found = check(draft, null, violations);
        barcodes.requireFree(checkedBarcodes, null);
        Product product = save(new Product(draft, found));
        barcodes.add(product, checkedBarcodes);
        return view(product);
    }

    /**
     * Replaces every field but the picture (W04.2). Deactivating is how a product in use is retired (FM-P-8).
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product does not exist
     * @throws ValidationException 400 with every violated rule
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} (also when a record the product refers to was
     *     deleted meanwhile), {@code NAME_NOT_UNIQUE}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProductView update(long id, long version, ProductDraft draft) {
        lockHierarchy(draft.links().parentProductId(), id);
        Product product = NamedRecords.find(products, id);
        OptimisticLocking.verify(version, product);
        ProductReferences found = check(draft, product, new ArrayList<>());
        boolean newPurchaseUnit = !Objects.equals(product.getPurchaseUnit(), found.purchaseUnit());
        product.change(draft, found);
        Product saved = save(product);
        if (newPurchaseUnit) {
            barcodes.purchaseUnitChanged(saved);
        }
        return view(saved);
    }

    /**
     * Deletes a product that nothing uses, with its tags, picture, barcodes and conversions (FM-P-8).
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product does not exist
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}, or
     *     {@code PRODUCT_IN_USE}: deactivate it instead
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(long id, long version) {
        lock(id);
        Product product = NamedRecords.find(products, id);
        OptimisticLocking.verify(version, product);
        NamedRecords.requireUnused(uses.count(RecordKind.PRODUCT, id), ErrorCodes.PRODUCT_IN_USE);
        Long picture = product.getPictureFileId();
        barcodes.deleteOf(product);
        conversions.deleteAll(conversions.findByScopeTypeAndScopeOwnerId(ConversionScope.PRODUCT, id));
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

    /** Saves; a referenced record deleted since {@link #check} asks for a retry, which then names the field. */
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
        return view(saved);
    }

    /**
     * FM-P-2: locks the parent and the product before anything is read, in the order of their ids. Two requests that
     * would build a second level together (A below B, B below C) both need the row of B and run one after the other;
     * so do a change of the purchase unit and a change of a barcode (FM-P-4).
     */
    private void lockHierarchy(@Nullable Long parentId, @Nullable Long ownId) {
        lock(Stream.of(parentId, ownId).filter(Objects::nonNull).toArray(Long[]::new));
    }

    private void lock(Long... ids) {
        ReadCommitted.require("Changing a product (FM-P-2, FM-P-4)");
        if (ids.length > 0) {
            products.findLockedByIdIn(List.of(ids));
        }
    }

    /** Checks the name first, then every other rule; those violated are reported together with the given ones. */
    private ProductReferences check(ProductDraft draft, @Nullable Product current, List<FieldViolation> violations) {
        NamedRecords.requireValidUniqueName(products, draft.name(), current == null ? null : current.getId());
        SingleLineText.violation(LABEL_TEXT_FIELD, draft.labelText(), Product.LABEL_TEXT_MAX_LENGTH)
                .ifPresent(violations::add);
        if (!draft.behaviour().stockTracked() && isPositive(draft)) { // FM-P-3
            violations.add(new FieldViolation(MIN_STOCK_FIELD, ErrorCodes.FIELD_STOCK_NOT_TRACKED));
        }
        violations.addAll(draft.shelfLife().violations());
        ProductReferences found = references.find(draft, current, violations);
        references.checkKeys(draft.keyIds(), current, violations);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return found;
    }

    private static boolean isPositive(ProductDraft draft) {
        return draft.amounts().minStockAmount() != null && draft.amounts().minStockAmount().signum() > 0;
    }

    private ProductView view(Product product) {
        Set<NutritionWarning> warnings = nutritionCheck.warnings(product);
        return ProductView.of(product, nutrition(product, warnings), tags(product.getKeyIds()),
                uses.count(RecordKind.PRODUCT, product.getId()));
    }

    private static @Nullable NutritionView nutrition(Product product, @Nullable Set<NutritionWarning> warnings) {
        Unit refUnit = product.getNutritionRefUnit();
        return refUnit == null ? null : new NutritionView(product.getNutritionRefAmount(), UnitSummary.of(refUnit),
                product.getNutritionValues(), warnings);
    }

    /** The keys by id, in display order. */
    private Map<Long, KeyTag> tags(Collection<Long> keyIds) {
        Map<Long, KeyTag> tags = new LinkedHashMap<>();
        keys.findTags(keyIds).forEach(tag -> tags.put(tag.id(), tag));
        return tags;
    }
}
