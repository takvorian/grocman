package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.PermissionArea;
import de.tiktak.grocman.security.domain.PermissionKind;
import de.tiktak.grocman.security.domain.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The fixed permissions for the role dialog (API-AUTH {@code GET /permissions}, W24.3, Q-SEC-5, D3). */
@RestController
@RequestMapping("/api/v1/permissions")
@Tag(name = "users")
public class PermissionsController {

    @GetMapping
    @RequiresPermission(Permission.USER_ADMIN)
    @Operation(summary = "The fixed permissions grouped by area and kind, for the permission matrix of the roles",
            description = "Areas and kinds in a stable order; an area has only the kinds for which a permission "
                    + "exists. Labels come from the texts common.enum.PermissionArea.*, common.enum.PermissionKind.* "
                    + "and common.enum.Permission.*.")
    public PermissionsResponse listPermissions() {
        List<PermissionAreaResponse> areas = Arrays.stream(PermissionArea.values())
                .map(area -> new PermissionAreaResponse(area, entries(area)))
                .filter(area -> !area.permissions().isEmpty())
                .toList();
        return new PermissionsResponse(List.of(PermissionKind.values()), areas);
    }

    private static List<PermissionEntryResponse> entries(PermissionArea area) {
        return Arrays.stream(Permission.values()).filter(permission -> PermissionArea.of(permission) == area)
                .sorted(Comparator.comparing(PermissionKind::of))
                .map(permission -> new PermissionEntryResponse(permission, PermissionKind.of(permission)))
                .toList();
    }
}
