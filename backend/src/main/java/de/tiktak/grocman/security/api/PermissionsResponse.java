package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.PermissionKind;
import java.util.List;

/**
 * The fixed permissions as the permission matrix of W24.3 shows them (API-AUTH {@code GET /permissions}, Q-SEC-5,
 * D3): rows are areas, columns are kinds. Labels are the texts {@code common.enum.PermissionArea.<AREA>},
 * {@code common.enum.PermissionKind.<KIND>} and {@code common.enum.Permission.<PERMISSION>}.
 *
 * @param kinds the columns, in the order shown
 * @param areas the rows, in the order shown, each with only the permissions that exist in it
 */
public record PermissionsResponse(List<PermissionKind> kinds, List<PermissionAreaResponse> areas) {
}
