package de.tiktak.grocman.security.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * The four shipped roles (Q-SEC-6), identified by this stable key. They are created at the first start with the name
 * {@code common.role.<KEY>} in the installation language (Q-I18N-7); afterwards their names are user data.
 */
public enum SystemRole {

    /** All permissions, always (also permissions added in later versions); not editable. */
    ADMINISTRATOR,
    /** D4: everything except writing master data, settings and users. */
    HOUSEHOLD,
    /** Every {@code *_READ} permission. */
    READ_ONLY,
    /** Scripts and apps: read, book, shopping, recipes, meal plan. */
    API_CLIENT;

    /** Prefix of the text key of the shipped name. */
    public static final String TEXT_KEY_PREFIX = "common.role.";

    /** The permissions the role is created with. */
    public Set<Permission> defaultPermissions() {
        return switch (this) {
            case ADMINISTRATOR -> EnumSet.allOf(Permission.class);
            case HOUSEHOLD -> EnumSet.complementOf(EnumSet.of(Permission.MASTERDATA_WRITE, Permission.SETTINGS_ADMIN,
                    Permission.USER_ADMIN));
            case READ_ONLY -> Permission.readPermissions();
            case API_CLIENT -> {
                Set<Permission> permissions = Permission.readPermissions();
                permissions.addAll(EnumSet.of(Permission.STOCK_BOOK, Permission.SHOPPING_WRITE,
                        Permission.RECIPE_WRITE, Permission.MEALPLAN_WRITE));
                yield permissions;
            }
        };
    }

    /** Whether name and permissions may be changed; the administrator role is fixed (Q-SEC-6). */
    public boolean isEditable() {
        return this != ADMINISTRATOR;
    }

    /** Text key of the shipped name, e.g. {@code common.role.HOUSEHOLD}. */
    public String textKey() {
        return TEXT_KEY_PREFIX + name();
    }
}
