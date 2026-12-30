package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.key.domain.KeyTag;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A product as read after the transaction (W04.2).
 *
 * @param pictureFileId picture of at most 1,024 px edge length (FM-P-9), JPEG or PNG
 * @param nutrition {@code null} without nutrition table
 * @param keys the tags (FM-K-4), in the order of their key types and of the keys
 */
public record ProductView(long id, long version, String name, @Nullable String description, ProductKind kind,
        @Nullable String labelText, @Nullable Long pictureFileId, boolean active, @Nullable RecordRef productGroup,
        @Nullable RecordRef parentProduct, UnitSummary stockUnit, @Nullable UnitSummary purchaseUnit,
        @Nullable UnitSummary consumeUnit, @Nullable RecordRef defaultContainerType,
        @Nullable RecordRef defaultLocation, @Nullable RecordRef consumeLocation, @Nullable RecordRef defaultStore,
        ProductBehaviour behaviour, ProductAmounts amounts, ShelfLife shelfLife, @Nullable NutritionView nutrition,
        List<KeyTag> keys, UseCounts uses, Instant createdAt) {

    public ProductView {
        keys = List.copyOf(keys);
    }

    /** @param tags the keys of the product (others are ignored), in display order */
    static ProductView of(Product product, @Nullable NutritionView nutrition, Map<Long, KeyTag> tags, UseCounts uses) {
        return new ProductView(product.getId(), product.getVersion(), product.getName(), product.getDescription(),
                product.getKind(), product.getLabelText(), product.getPictureFileId(), product.isActive(),
                ref(product.getProductGroup()), ref(product.getParentProduct()),
                UnitSummary.of(product.getStockUnit()), unit(product.getPurchaseUnit()),
                unit(product.getConsumeUnit()), containerType(product.getDefaultContainerType()),
                ref(product.getDefaultLocation()), ref(product.getConsumeLocation()), ref(product.getDefaultStore()),
                product.getBehaviour(), product.getAmounts(), product.getShelfLife(), nutrition,
                tags.values().stream().filter(tag -> product.getKeyIds().contains(tag.id())).toList(),
                Objects.requireNonNull(uses), product.getCreatedAt());
    }

    private static @Nullable RecordRef ref(@Nullable NamedRecord record) {
        return record == null ? null : RecordRef.of(record);
    }

    private static @Nullable UnitSummary unit(@Nullable Unit unit) {
        return unit == null ? null : UnitSummary.of(unit);
    }

    private static @Nullable RecordRef containerType(@Nullable ContainerType type) {
        return type == null ? null : new RecordRef(type.getId(), type.getName());
    }
}
