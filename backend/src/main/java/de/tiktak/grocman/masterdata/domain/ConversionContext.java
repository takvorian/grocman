package de.tiktak.grocman.masterdata.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * For whom an amount is converted (FM-U-3): the scopes whose conversions count, most specific first – barcode →
 * product → parent product → global. Global conversions always count.
 *
 * @param levels the levels in the order of {@link ResolutionLevel}, each at most once, the last one global
 */
public record ConversionContext(List<Level> levels) {

    /** The conversions of {@code scope} owned by {@code ownerId} count at {@code level}. */
    public record Level(ResolutionLevel level, ConversionScope scope, long ownerId) {
    }

    private static final Level GLOBAL = new Level(ResolutionLevel.GLOBAL, ConversionScope.GLOBAL,
            UnitConversion.GLOBAL_OWNER);

    public ConversionContext {
        levels = List.copyOf(levels);
        for (int index = 1; index < levels.size(); index++) {
            if (levels.get(index - 1).level().compareTo(levels.get(index).level()) >= 0) {
                throw new IllegalArgumentException("Levels must be distinct and most specific first");
            }
        }
        if (levels.isEmpty() || !levels.getLast().equals(GLOBAL)) {
            throw new IllegalArgumentException("The last level must be the global one");
        }
    }

    /** The product the amount belongs to; empty when only the global conversions count. */
    Optional<Long> productId() {
        return levels.stream().filter(level -> level.level() == ResolutionLevel.PRODUCT).map(Level::ownerId)
                .findFirst();
    }

    /** Only the global conversions: no product given. */
    public static ConversionContext global() {
        return new ConversionContext(List.of(GLOBAL));
    }

    /** The conversions of a product, of its parent product (if any) and the global ones. */
    public static ConversionContext forProduct(long productId, @Nullable Long parentProductId) {
        return new ConversionContext(productLevels(productId, parentProductId));
    }

    /** Likewise for a product that is not saved yet and has no conversions of its own. */
    static ConversionContext forNewProduct(@Nullable Long parentProductId) {
        return new ConversionContext(parentLevels(parentProductId));
    }

    /** The conversions of a barcode, of its product, of the product's parent (if any) and the global ones. */
    public static ConversionContext forBarcode(long barcodeId, long productId, @Nullable Long parentProductId) {
        List<Level> levels = new ArrayList<>();
        levels.add(new Level(ResolutionLevel.BARCODE, ConversionScope.BARCODE, barcodeId));
        levels.addAll(productLevels(productId, parentProductId));
        return new ConversionContext(levels);
    }

    private static List<Level> productLevels(long productId, @Nullable Long parentProductId) {
        List<Level> levels = new ArrayList<>();
        levels.add(new Level(ResolutionLevel.PRODUCT, ConversionScope.PRODUCT, productId));
        levels.addAll(parentLevels(parentProductId));
        return levels;
    }

    private static List<Level> parentLevels(@Nullable Long parentProductId) {
        List<Level> levels = new ArrayList<>();
        if (parentProductId != null) {
            levels.add(new Level(ResolutionLevel.PARENT_PRODUCT, ConversionScope.PRODUCT, parentProductId));
        }
        levels.add(GLOBAL);
        return levels;
    }
}
