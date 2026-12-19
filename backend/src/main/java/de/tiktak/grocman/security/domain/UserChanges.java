package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.api.Patch;
import java.util.Set;

/**
 * Changes of a user by the user administration (W24.1); an absent property stays unchanged. The user name cannot be
 * changed.
 *
 * @param profile display name, e-mail address and language, with the rules of the own profile
 * @param roleIds the new roles, at least one
 * @param active whether the user may sign in and use tokens
 */
public record UserChanges(ProfileChanges profile, Patch<Set<Long>> roleIds, Patch<Boolean> active) {
}
