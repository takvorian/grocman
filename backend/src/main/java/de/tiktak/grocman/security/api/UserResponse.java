package de.tiktak.grocman.security.api;

import de.tiktak.grocman.common.api.Ref;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A user in the user administration (API-AUTH {@code /users}, W24.1).
 *
 * @param version version of the user, to send with changes (API-C-6)
 * @param username the sign-in name; cannot be changed
 * @param language preferred language as BCP-47 tag, if set
 * @param roles the user's roles, sorted by name
 * @param active whether the user can sign in and use access tokens
 * @param passwordSet whether the user can sign in with a password; {@code false} for a technical user who works only
 *     with access tokens
 * @param mustChangePassword the user must change the password at the next sign-in (W01.3)
 * @param lastLoginAt last successful sign-in (web or app); absent when the user never signed in
 */
public record UserResponse(Long id, Long version, String username, String displayName, @Nullable String email,
        @Nullable String language, List<Ref> roles, Boolean active, Boolean passwordSet, Boolean mustChangePassword,
        @Nullable Instant lastLoginAt) {
}
