package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.security.domain.UserProfile.RoleSummary;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A user as the user administration shows it (W24.1).
 *
 * @param version for optimistic locking of changes (API-C-6)
 * @param roles the roles, sorted by name
 * @param passwordSet whether the user can sign in with a password; {@code false} for a technical user
 * @param mustChangePassword the user must change the password at the next sign-in (W01.3)
 * @param lastLoginAt last successful sign-in (web or app); {@code null} when the user never signed in
 */
public record ManagedUser(long id, long version, String username, String displayName, @Nullable String email,
        @Nullable String language, List<RoleSummary> roles, boolean active, boolean passwordSet,
        boolean mustChangePassword, @Nullable Instant lastLoginAt) {

    public ManagedUser {
        roles = List.copyOf(roles);
    }

    static ManagedUser of(UserAccount user, @Nullable Instant lastLoginAt) {
        List<RoleSummary> roles = user.getRoles().stream().map(role -> new RoleSummary(role.getId(), role.getName()))
                .sorted(Comparator.comparing(RoleSummary::name).thenComparing(RoleSummary::id)).toList();
        return new ManagedUser(user.getId(), user.getVersion(), user.getUsername(), user.getDisplayName(),
                user.getEmail().orElse(null), user.getLanguage().orElse(null), roles, user.isActive(),
                user.getPasswordHash().isPresent(), user.isMustChangePassword(), lastLoginAt);
    }
}
