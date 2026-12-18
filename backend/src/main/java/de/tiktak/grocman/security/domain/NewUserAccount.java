package de.tiktak.grocman.security.domain;

import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Data of a new user (W24.1).
 *
 * @param roleIds at least one role
 * @param password initial password; {@code null} for a technical user without password sign-in
 * @param mustChangePassword the user must change the password at the first sign-in (W01.3)
 */
public record NewUserAccount(String username, String displayName, @Nullable String email, @Nullable String language,
        Set<Long> roleIds, @Nullable String password, boolean mustChangePassword) {

    public NewUserAccount {
        roleIds = Set.copyOf(roleIds);
    }

    /** Never prints the password (logs, exception messages). */
    @Override
    public String toString() {
        return "NewUserAccount[username=" + username + ", displayName=" + displayName + ", email=" + email
                + ", language=" + language + ", roleIds=" + roleIds + ", password=***, mustChangePassword="
                + mustChangePassword + "]";
    }
}
