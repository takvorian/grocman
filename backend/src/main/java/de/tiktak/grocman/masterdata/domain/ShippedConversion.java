package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;

/**
 * The global conversions shipped with the installation (FM-U-7): 1 {@link #from()} = {@link #factor()} ×
 * {@link #to()}. Bulb ↔ clove is deliberately not global; it is maintained per product (garlic: 1 bulb = 10 cloves).
 */
public enum ShippedConversion {

    KILOGRAM_GRAM(ShippedUnit.KILOGRAM, ShippedUnit.GRAM, 1000),
    LITRE_MILLILITRE(ShippedUnit.LITRE, ShippedUnit.MILLILITRE, 1000),
    TABLESPOON_MILLILITRE(ShippedUnit.TABLESPOON, ShippedUnit.MILLILITRE, 15),
    TEASPOON_MILLILITRE(ShippedUnit.TEASPOON, ShippedUnit.MILLILITRE, 5),
    CUP_MILLILITRE(ShippedUnit.CUP, ShippedUnit.MILLILITRE, 250);

    private final ShippedUnit from;
    private final ShippedUnit to;
    private final BigDecimal factor;

    ShippedConversion(ShippedUnit from, ShippedUnit to, long factor) {
        this.from = from;
        this.to = to;
        this.factor = BigDecimal.valueOf(factor);
    }

    public ShippedUnit from() {
        return from;
    }

    public ShippedUnit to() {
        return to;
    }

    public BigDecimal factor() {
        return factor;
    }
}
