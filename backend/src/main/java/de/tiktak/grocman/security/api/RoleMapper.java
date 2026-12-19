package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RoleChanges;
import de.tiktak.grocman.security.domain.RoleDetails;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Maps roles between API and domain; permissions in their declaration order. */
@Component
public class RoleMapper {

    public RoleResponse toResponse(RoleDetails role) {
        return new RoleResponse(role.id(), role.version(), role.name(), role.systemKey(), role.editable(),
                role.deletable(), role.permissions().stream().sorted().toList(), role.userCount());
    }

    public Set<Permission> toPermissions(Collection<Permission> permissions) {
        Set<Permission> set = EnumSet.noneOf(Permission.class);
        set.addAll(permissions);
        return set;
    }

    public RoleChanges toChanges(RoleUpdateRequest request) {
        Patch<Set<Permission>> permissions = request.permissions().map(this::toPermissions);
        return new RoleChanges(request.name(), permissions);
    }
}
