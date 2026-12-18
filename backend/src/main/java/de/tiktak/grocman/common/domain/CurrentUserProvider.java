package de.tiktak.grocman.common.domain;

import java.util.Optional;

/**
 * Supplies the id of the user on whose behalf the current request runs; used for the audit columns
 * {@code created_by}/{@code updated_by} (Q-SEC-10).
 *
 * <p>The default bean (see {@code CommonDefaultsConfig}) always returns empty, i.e. "system". The security module
 * replaces it simply by declaring its own bean of this type.
 */
@FunctionalInterface
public interface CurrentUserProvider {

    /** The current user's id, or empty when no user is signed in (system actions, start-up, jobs). */
    Optional<Long> currentUserId();
}
