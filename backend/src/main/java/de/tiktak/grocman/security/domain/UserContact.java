package de.tiktak.grocman.security.domain;

import org.jspecify.annotations.Nullable;

/**
 * How a user is reached (FM-N-2, FM-N-4): what other modules need to write to somebody.
 *
 * @param email {@code null} when the user has none
 * @param language language tag of the user's choice, {@code null} for the default language of the installation
 */
public record UserContact(long id, String displayName, @Nullable String email, @Nullable String language,
        boolean active) {

    static UserContact of(UserAccount user) {
        return new UserContact(user.getId(), user.getDisplayName(), user.getEmail().orElse(null),
                user.getLanguage().orElse(null), user.isActive());
    }
}
