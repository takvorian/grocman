package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;
import de.tiktak.grocman.masterdata.persistence.LocationRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import de.tiktak.grocman.setting.domain.SettingsService;
import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** What a product gets when nothing is said (FM-P-1, FM-NU-2). */
@Component
class ProductDefaults {

    /** FM-NU-2: values are given per 100 g or 100 ml. */
    static final BigDecimal NUTRITION_REF_AMOUNT = BigDecimal.valueOf(100);

    private final SettingsService settings;
    private final UnitRepository units;
    private final LocationRepository locations;

    ProductDefaults(SettingsService settings, UnitRepository units, LocationRepository locations) {
        this.settings = settings;
        this.units = units;
        this.locations = locations;
    }

    /** FM-P-1: fills the stock unit and the default location from the settings where {@code links} names none. */
    ProductLinks applyTo(ProductLinks links) {
        Long unit = units.findById(settings.value(ProductSettings.DEFAULT_UNIT)).filter(Unit::isActive)
                .map(Unit::getId).orElse(null);
        Long location = locations.findById(settings.value(ProductSettings.DEFAULT_LOCATION))
                .filter(Location::isActive).map(Location::getId).orElse(null);
        return links.withDefaults(unit, location);
    }

    /** FM-P-1: a new product of which nothing is said yet; it has no name. */
    ProductDraft newProduct() {
        return new ProductDraft("", null, ProductKind.FOOD, null, true,
                applyTo(new ProductLinks(null, null, null, null, null, null, null, null, null)),
                ProductBehaviour.DEFAULT, new ProductAmounts(null, null, null), ShelfLife.DEFAULT, null, List.of());
    }

    /** FM-NU-2: the reference amount of a nutrition table, the default one where it names none. */
    static BigDecimal nutritionRefAmount(NutritionDraft nutrition) {
        return nutrition.refAmount() == null ? NUTRITION_REF_AMOUNT : nutrition.refAmount();
    }

    /** FM-NU-2: the units of a nutrition table that names none. */
    NutritionUnits nutritionUnits() {
        return new NutritionUnits(nutritionUnit(ShippedUnit.GRAM), nutritionUnit(ShippedUnit.MILLILITRE));
    }

    private @Nullable Unit nutritionUnit(ShippedUnit shipped) {
        return units.findByShippedUnit(shipped).filter(Unit::isActive).orElse(null);
    }

    /**
     * Gram, and millilitre for liquids, i.e. products counted in a volume unit. {@code null} when the user deleted or
     * deactivated that shipped unit, like an unusable default of {@link #applyTo}: the request must then name the
     * unit. A liquid never falls back to gram, which would change what the values mean.
     */
    record NutritionUnits(@Nullable Unit gram, @Nullable Unit millilitre) {

        static final NutritionUnits NOT_NEEDED = new NutritionUnits(null, null);

        @Nullable Unit forStockUnit(@Nullable Unit stockUnit) {
            return stockUnit != null && stockUnit.getKind() == UnitKind.VOLUME ? millilitre : gram;
        }
    }
}
