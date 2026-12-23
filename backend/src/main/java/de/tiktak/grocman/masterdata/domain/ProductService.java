package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.OptimisticLocking;
import de.tiktak.grocman.common.domain.ReadCommitted;
import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.ProductSpecifications;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Products (FM-P, W04 to W06). Uploads of pictures come through {@link ProductPictureService}. Who uses a product
 * (stock, bookings, recipes, shopping) reports it with a {@link RecordUseCounter} for one of the {@code PRODUCT_…}
 * uses of {@link RecordUse} and a foreign key to {@code product(id)}.
 *
 * <p>Changes run in {@code READ_COMMITTED}: the check of the one-level hierarchy (FM-P-2) must see what another
 * transaction committed while this one waited for its lock. A caller with a transaction of its own must start it with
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
    private static final List<String> REFERENCE_FOREIGN_KEYS = List.of(TAG_FOREIGN_KEY, "fk_product_product_group",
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

    ProductService(ProductRepository products, ProductReferenceFinder references, ProductDefaults defaults,
            NutritionCheck nutritionCheck, BookingKeyService keys, FileService files, RecordUses uses) {
        this.products = products;
        this.references = references;
        this.defaults = defaults;
        this.nutritionCheck = nutritionCheck;
        this.keys = keys;
        this.files = files;
        this.uses = uses;
    }

    /** One page of products, active or not (FM-P-8: selection lists filter by active); without nutrition warnings. */
    @Transactional(readOnly = true)
    public Page<ProductView> list(ProductFilter filter, Pageable pageable) {
        Page<Product> page = products.findAll(ProductSpecifications.matching(filter), sorted(pageable));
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

    /**
     * Creates a product without picture (FM-P-1).
     *
     * @param useDefaults whether a missing stock unit and default location come from the settings
     *     ({@link ProductSettings})
     * @throws ValidationException 400 with every violated rule
     * @throws ConflictException 409 {@code NAME_NOT_UNIQUE}, or {@code CONCURRENT_MODIFICATION} when a record the
     *     product refers to was deleted meanwhile
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProductView create(ProductDraft entered, boolean useDefaults) {
        ProductDraft draft = useDefaults ? entered.withLinks(defaults.applyTo(entered.links())) : entered;
        lockHierarchy(draft.links().parentProductId(), null);
        ProductReferences found = check(draft, null);
        return view(save(new Product(draft, found)));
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
        ProductReferences found = check(draft, product);
        product.change(draft, found);
        return view(save(product));
    }

    /**
     * Deletes a product that nothing uses, with its tags and its picture (FM-P-8).
     *
     * @throws de.tiktak.grocman.common.error.NotFoundException 404 when the product does not exist
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION}, or
     *     {@code PRODUCT_IN_USE}: deactivate it instead
     */
    @Transactional
    public void delete(long id, long version) {
        Product product = NamedRecords.find(products, id);
        OptimisticLocking.verify(version, product);
        NamedRecords.requireUnused(uses.count(RecordKind.PRODUCT, id), ErrorCodes.PRODUCT_IN_USE);
        Long picture = product.getPictureFileId();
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
        try {
            return NamedRecords.saveAndFlush(products, product, NAME_CONSTRAINT);
        } catch (DataIntegrityViolationException rejected) {
            if (REFERENCE_FOREIGN_KEYS.stream().anyMatch(name -> UniqueViolations.isViolated(rejected, name))) {
                throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
            }
            throw rejected;
        }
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
     * would build a second level together (A below B, B below C) both need the row of B and run one after the other.
     */
    private void lockHierarchy(@Nullable Long parentId, @Nullable Long ownId) {
        ReadCommitted.require("Changing a product (FM-P-2)");
        if (parentId != null) {
            products.findLockedByIdIn(ownId == null ? List.of(parentId) : List.of(parentId, ownId));
        }
    }

    /** Checks the name and every other rule; all violated rules are reported together. */
    private ProductReferences check(ProductDraft draft, @Nullable Product current) {
        NamedRecords.requireValidUniqueName(products, draft.name(), current == null ? null : current.getId());
        List<FieldViolation> violations = new ArrayList<>();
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

    private static Pageable sorted(Pageable pageable) {
        Sort sort = Sort.by(pageable.getSort().stream()
                .map(order -> order.withProperty(SORT_ALIASES.getOrDefault(order.getProperty(), order.getProperty()))
                        .nullsLast())
                .toList());
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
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
