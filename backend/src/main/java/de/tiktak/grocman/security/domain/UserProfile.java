package de.tiktak.grocman.security.domain;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A user as shown to the user (API-AUTH {@code GET /me}).
 *
 * @param version the version of the user, for optimistic locking of {@code PATCH /me} (API-C-6)
 */
public record UserProfile(long id, long version, String username, String displayName, @Nullable String email,
        @Nullable String language, List<RoleSummary> roles, Set<Permission> permissions, boolean mustChangePassword) {

    /** Id and name of a role. */
    public record RoleSummary(long id, String name) {
    }

    public UserProfile {
        roles = List.copyOf(roles);
        permissions = Set.copyOf(permissions);
    }

    static UserProfile of(UserAccount user) {
        List<RoleSummary> roles = user.getRoles().stream().map(role -> new RoleSummary(role.getId(), role.getName()))
                .sorted(Comparator.comparing(RoleSummary::name).thenComparing(RoleSummary::id)).toList();
        return new UserProfile(user.getId(), user.getVersion(), user.getUsername(), user.getDisplayName(),
                user.getEmail().orElse(null), user.getLanguage().orElse(null), roles, user.effectivePermissions(),
                user.isMustChangePassword());
    }
}
