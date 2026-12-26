package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import org.hibernate.annotations.BatchSize;
import org.jspecify.annotations.Nullable;

/**
 * A product (FM-P): the centre of stock, shopping, recipes and labels. The name is unique ignoring case and accents. A
 * product in use is deactivated, not deleted (FM-P-8). {@link ProductService} keeps the rules.
 */
@Entity
public class Product extends NamedRecord {

    /** Longest description (column {@code description}). */
    public static final int DESCRIPTION_MAX_LENGTH = 2000;
    /** Longest label text (column {@code label_text}). */
    public static final int LABEL_TEXT_MAX_LENGTH = 100;
    /** Most tags of one product (FM-K-4). */
    public static final int MAX_KEYS = 100;
    private static final int KIND_LENGTH = 20;
    /** Products of one list page whose tags are loaded by one query. */
    private static final int KEYS_BATCH_SIZE = 200;

    @Column(length = DESCRIPTION_MAX_LENGTH)
    private @Nullable String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = KIND_LENGTH)
    private ProductKind kind;

    @Column(length = LABEL_TEXT_MAX_LENGTH)
    private @Nullable String labelText;

    /** A file of the file module (foreign key to {@code stored_file}) of at most 1,024 px edge length (FM-P-9). */
    @Column
    private @Nullable Long pictureFileId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_group_id")
    private @Nullable ProductGroup productGroup;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_product_id")
    private @Nullable Product parentProduct;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_unit_id", nullable = false)
    private Unit stockUnit;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_unit_id")
    private @Nullable Unit purchaseUnit;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "consume_unit_id")
    private @Nullable Unit consumeUnit;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "default_container_type_id")
    private @Nullable ContainerType defaultContainerType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "default_location_id")
    private @Nullable Location defaultLocation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "consume_location_id")
    private @Nullable Location consumeLocation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "default_store_id")
    private @Nullable Store defaultStore;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nutrition_ref_unit_id")
    private @Nullable Unit nutritionRefUnit;

    @Embedded
    private ProductBehaviour behaviour;

    /** {@code null} when none of the amounts is set (an embedded value without values). */
    @Embedded
    private @Nullable ProductAmounts amounts;

    @Embedded
    private ShelfLife shelfLife;

    /** Set exactly when the product has a nutrition table, together with {@code nutritionRefUnit} (FM-NU-2). */
    @Column(precision = 15, scale = UnitConverter.AMOUNT_SCALE)
    private @Nullable BigDecimal nutritionRefAmount;

    /** {@code null} when nothing is known. */
    @Embedded
    private @Nullable NutritionValues nutritionValues;

    /** The tags (FM-K-4): ids of keys of the key module (foreign key to {@code booking_key}). */
    @ElementCollection
    @CollectionTable(name = "product_key", joinColumns = @JoinColumn(name = "product_id", nullable = false))
    @Column(name = "key_id", nullable = false)
    @BatchSize(size = KEYS_BATCH_SIZE)
    private Set<Long> keyIds = new HashSet<>();

    protected Product() {
    }

    /** A new product without picture; the draft and the references have been checked. */
    Product(ProductDraft draft, ProductReferences references) {
        super(draft.name(), draft.active());
        store(draft, references);
    }

    /** Replaces everything but the picture. */
    void change(ProductDraft draft, ProductReferences references) {
        rename(draft.name());
        setActive(draft.active());
        store(draft, references);
    }

    /** What a user would enter for this product; its tags by ascending id. */
    ProductDraft toDraft() {
        ProductLinks links = new ProductLinks(idOf(productGroup), idOf(parentProduct), stockUnit.getId(),
                idOf(purchaseUnit), idOf(consumeUnit), idOf(defaultContainerType), idOf(defaultLocation),
                idOf(consumeLocation), idOf(defaultStore));
        NutritionDraft nutrition = nutritionRefUnit == null ? null
                : new NutritionDraft(nutritionRefAmount, nutritionRefUnit.getId(), getNutritionValues());
        return new ProductDraft(getName(), description, kind, labelText, isActive(), links, behaviour, getAmounts(),
                shelfLife, nutrition, keyIds.stream().sorted().toList());
    }

    private static @Nullable Long idOf(@Nullable BaseEntity record) {
        return record == null ? null : record.getId();
    }

    private void store(ProductDraft draft, ProductReferences references) {
        description = OrderedRecord.optionalText(draft.description());
        kind = draft.kind();
        labelText = SingleLineText.stored(draft.labelText());
        behaviour = draft.behaviour();
        amounts = draft.amounts().asStored();
        shelfLife = draft.shelfLife();
        refer(references);
        changeNutrition(draft.nutrition());
        Set<Long> newKeys = Set.copyOf(draft.keyIds());
        if (!keyIds.equals(newKeys)) {
            keyIds.retainAll(newKeys);
            keyIds.addAll(newKeys);
        }
    }

    private void refer(ProductReferences references) {
        productGroup = references.productGroup();
        parentProduct = references.parentProduct();
        stockUnit = references.stockUnit();
        purchaseUnit = references.purchaseUnit();
        consumeUnit = references.consumeUnit();
        defaultContainerType = references.defaultContainerType();
        defaultLocation = references.defaultLocation();
        consumeLocation = references.consumeLocation();
        defaultStore = references.defaultStore();
        nutritionRefUnit = references.nutritionRefUnit();
    }

    private void changeNutrition(@Nullable NutritionDraft nutrition) {
        if (nutrition == null) {
            nutritionRefAmount = null;
            nutritionValues = null;
            return;
        }
        nutritionRefAmount = StoredAmount.of(
                Objects.requireNonNullElse(nutrition.refAmount(), ProductDefaults.NUTRITION_REF_AMOUNT));
        nutritionValues = nutrition.values().asStored();
    }

    public @Nullable String getDescription() {
        return description;
    }

    public ProductKind getKind() {
        return kind;
    }

    public @Nullable String getLabelText() {
        return labelText;
    }

    public @Nullable Long getPictureFileId() {
        return pictureFileId;
    }

    void setPictureFileId(@Nullable Long pictureFileId) {
        this.pictureFileId = pictureFileId;
    }

    public @Nullable ProductGroup getProductGroup() {
        return productGroup;
    }

    public @Nullable Product getParentProduct() {
        return parentProduct;
    }

    public Unit getStockUnit() {
        return stockUnit;
    }

    public @Nullable Unit getPurchaseUnit() {
        return purchaseUnit;
    }

    public @Nullable Unit getConsumeUnit() {
        return consumeUnit;
    }

    public @Nullable ContainerType getDefaultContainerType() {
        return defaultContainerType;
    }

    public @Nullable Location getDefaultLocation() {
        return defaultLocation;
    }

    public @Nullable Location getConsumeLocation() {
        return consumeLocation;
    }

    public @Nullable Store getDefaultStore() {
        return defaultStore;
    }

    public @Nullable Unit getNutritionRefUnit() {
        return nutritionRefUnit;
    }

    public ProductBehaviour getBehaviour() {
        return behaviour;
    }

    public ProductAmounts getAmounts() {
        return amounts == null ? new ProductAmounts(null, null, null) : amounts;
    }

    public ShelfLife getShelfLife() {
        return shelfLife;
    }

    public @Nullable BigDecimal getNutritionRefAmount() {
        return nutritionRefAmount;
    }

    public NutritionValues getNutritionValues() {
        return nutritionValues == null ? NutritionValues.UNKNOWN : nutritionValues;
    }

    public Set<Long> getKeyIds() {
        return Set.copyOf(keyIds);
    }
}
