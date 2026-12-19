package de.tiktak.grocman.security.domain;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The fixed permissions (Q-SEC-5). Roles bundle them; endpoints require them with {@link RequiresPermission}.
 * Labels are the texts {@code common.enum.Permission.<NAME>}.
 */
public enum Permission {
    STOCK_READ,
    STOCK_BOOK,
    STOCK_REVERSE,
    SHOPPING_READ,
    SHOPPING_WRITE,
    INVENTORY_READ,
    INVENTORY_WRITE,
    RECIPE_READ,
    RECIPE_WRITE,
    /** Includes cooking. */
    MEALPLAN_READ,
    MEALPLAN_WRITE,
    MASTERDATA_READ,
    MASTERDATA_WRITE,
    KEYS_WRITE,
    JOURNAL_READ,
    /** Settings, texts, import. */
    SETTINGS_ADMIN,
    USER_ADMIN;

    /** Separates area and kind in a name: {@code <AREA>_<KIND>} ({@link PermissionArea}, {@link PermissionKind}). */
    static final char SEPARATOR = '_';
    private static final String READ_SUFFIX = "_READ";

    /** Every {@code *_READ} permission. */
    public static Set<Permission> readPermissions() {
        return Arrays.stream(values()).filter(permission -> permission.name().endsWith(READ_SUFFIX))
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Permission.class)));
    }
}
