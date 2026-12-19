package de.tiktak.grocman.security.domain;

/**
 * What a {@link Permission} allows within its {@link PermissionArea}: the column of the permission matrix of W24.3, in
 * the order shown (D3: an area has only the columns for which a permission exists). Labels are the texts
 * {@code common.enum.PermissionKind.<NAME>}.
 */
public enum PermissionKind {
    READ,
    BOOK,
    REVERSE,
    WRITE,
    ADMIN;

    /** The kind of {@code permission}: the part of its name after the last underscore ({@code STOCK_BOOK} → BOOK). */
    public static PermissionKind of(Permission permission) {
        String name = permission.name();
        return valueOf(name.substring(name.lastIndexOf(Permission.SEPARATOR) + 1));
    }
}
