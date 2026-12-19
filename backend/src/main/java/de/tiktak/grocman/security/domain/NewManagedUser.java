package de.tiktak.grocman.security.domain;

import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A user created by the user administration (W24.1).
 *
 * @param roleIds at least one role
 * @param password initial password, to be changed at the first sign-in; {@code null} for a technical user who works
 *     only with access tokens
 */
public record NewManagedUser(String username, String displayName, @Nullable String email, @Nullable String language,
        Set<Long> roleIds, @Nullable String password) {

    public NewManagedUser {
        roleIds = Set.copyOf(roleIds);
    }

    /** Never prints the password (logs, exception messages). */
    @Override
    public String toString() {
        return "NewManagedUser[username=" + username + ", displayName=" + displayName + ", email=" + email
                + ", language=" + language + ", roleIds=" + roleIds + ", password=***]";
    }
}
