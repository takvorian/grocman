package de.tiktak.grocman.security.persistence;

import java.util.Collection;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** The user list of the user administration (W24.1), with the last sign-in from the login state. */
public interface UserAccountSearch {

    /** Sort property of the last sign-in; users who never signed in count as the earliest. */
    String LAST_LOGIN_AT = "lastLoginAt";
    /** Sort property of the user name; sorted by its comparison key, so that case does not matter. */
    String USERNAME = "username";

    /**
     * One page of users.
     *
     * @param text when not blank: part of the user name (compared by its key, ignoring case and accents), of the
     *     display name or of the e-mail address (both ignoring case)
     * @param active when not {@code null}: only active or only inactive users
     * @param roleIds when not empty: only users holding at least one of these roles
     * @param pageable sortable by {@value #USERNAME}, {@code displayName}, {@code active}, {@value #LAST_LOGIN_AT} and
     *     {@code id}
     */
    Page<UserAccountRow> search(@Nullable String text, @Nullable Boolean active, Collection<Long> roleIds,
            Pageable pageable);
}
