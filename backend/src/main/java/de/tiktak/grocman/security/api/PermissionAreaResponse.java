package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.PermissionArea;
import java.util.List;

/**
 * One row of the permission matrix (W24.3).
 *
 * @param permissions the permissions of the area, in the order of the kinds
 */
public record PermissionAreaResponse(PermissionArea area, List<PermissionEntryResponse> permissions) {
}
