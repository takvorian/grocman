package de.tiktak.grocman.security.domain;

/**
 * The area of a {@link Permission}: the row of the permission matrix of W24.3, in the order shown. Labels are the texts
 * {@code common.enum.PermissionArea.<NAME>}.
 */
public enum PermissionArea {
    STOCK,
    SHOPPING,
    INVENTORY,
    RECIPE,
    MEALPLAN,
    MASTERDATA,
    KEYS,
    JOURNAL,
    SETTINGS,
    USER;

    /** The area of {@code permission}: the part of its name before the last underscore ({@code STOCK_BOOK} → STOCK). */
    public static PermissionArea of(Permission permission) {
        String name = permission.name();
        return valueOf(name.substring(0, name.lastIndexOf(Permission.SEPARATOR)));
    }
}
