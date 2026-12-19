package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.PermissionKind;

/** A permission and its column in the permission matrix (W24.3). */
public record PermissionEntryResponse(Permission permission, PermissionKind kind) {
}
