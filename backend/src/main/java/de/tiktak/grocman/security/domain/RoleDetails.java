package de.tiktak.grocman.security.domain;

import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A role as the role administration shows it (W24.3).
 *
 * @param version for optimistic locking of changes (API-C-6)
 * @param systemKey the stable key of a shipped role; {@code null} for roles created by users
 * @param editable whether name and permissions can be changed (not for the administrator role, Q-SEC-6)
 * @param deletable whether the role can be deleted at all (not the shipped roles); a role still held by users
 *     cannot be deleted either
 * @param permissions the effective permissions: every permission for the administrator role
 * @param userCount number of users holding the role
 */
public record RoleDetails(long id, long version, String name, @Nullable SystemRole systemKey, boolean editable,
        boolean deletable, Set<Permission> permissions, long userCount) {

    public RoleDetails {
        permissions = Set.copyOf(permissions);
    }

    static RoleDetails of(Role role, long userCount) {
        return new RoleDetails(role.getId(), role.getVersion(), role.getName(), role.getSystemKey().orElse(null),
                role.isEditable(), role.isDeletable(), role.effectivePermissions(), userCount);
    }
}
