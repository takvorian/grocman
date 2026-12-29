package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.UnitKind;

/**
 * The units shipped with the installation (FM-U-7), in the order they are created. Each is created once, at the first
 * installation, with the texts {@code common.unitName.<VALUE>}, {@code common.unitPlural.<VALUE>} and
 * {@code common.unitAbbreviation.<VALUE>} in the installation language (Q-I18N-7); afterwards it is user data. The
 * value is stored with the unit ({@code unit.shipped_unit}), so later modules find a shipped unit again whatever it is
 * called now ({@link UnitService#findShipped}).
 */
public enum ShippedUnit {

    GRAM(UnitKind.WEIGHT, 0),
    KILOGRAM(UnitKind.WEIGHT, 3),
    MILLILITRE(UnitKind.VOLUME, 0),
    LITRE(UnitKind.VOLUME, 3),
    PIECE(UnitKind.COUNT, 1),
    PACKAGE(UnitKind.PACKAGE, 1),
    CAN(UnitKind.PACKAGE, 1),
    JAR(UnitKind.PACKAGE, 1),
    BOTTLE(UnitKind.PACKAGE, 1),
    BUNCH(UnitKind.PACKAGE, 1),
    BULB(UnitKind.COUNT, 1),
    CLOVE(UnitKind.COUNT, 0),
    PORTION(UnitKind.COUNT, 1),
    TABLESPOON(UnitKind.KITCHEN, 1),
    TEASPOON(UnitKind.KITCHEN, 1),
    CUP(UnitKind.KITCHEN, 2),
    PINCH(UnitKind.KITCHEN, 0);

    private static final String NAME_KEY = "common.unitName.";
    private static final String PLURAL_KEY = "common.unitPlural.";
    private static final String ABBREVIATION_KEY = "common.unitAbbreviation.";

    private final UnitKind kind;
    private final int decimals;

    ShippedUnit(UnitKind kind, int decimals) {
        this.kind = kind;
        this.decimals = decimals;
    }

    public UnitKind kind() {
        return kind;
    }

    public int decimals() {
        return decimals;
    }

    /** Text key of the shipped name, e.g. {@code common.unitName.GRAM}. */
    public String nameKey() {
        return NAME_KEY + name();
    }

    public String pluralKey() {
        return PLURAL_KEY + name();
    }

    public String abbreviationKey() {
        return ABBREVIATION_KEY + name();
    }
}
