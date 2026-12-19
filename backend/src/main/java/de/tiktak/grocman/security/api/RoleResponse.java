package de.tiktak.grocman.security.api;

import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.SystemRole;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A role (API-AUTH {@code /roles}, W24.3, Q-SEC-5, Q-SEC-6).
 *
 * @param version version of the role, to send with changes (API-C-6)
 * @param systemKey stable key of a shipped role; absent for roles created by users
 * @param editable whether name and permissions can be changed (not for the administrator role)
 * @param deletable whether the role can be deleted at all (not the shipped roles); a role still held by users cannot
 *     be deleted either (userCount)
 * @param permissions the permissions in their declaration order; every permission for the administrator role, also
 *     those added in later versions
 * @param userCount number of users holding the role
 */
public record RoleResponse(Long id, Long version, String name, @Nullable SystemRole systemKey, Boolean editable,
        Boolean deletable, List<Permission> permissions, Long userCount) {
}
