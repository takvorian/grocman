package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.api.Patch;
import java.util.Set;

/**
 * Changes of a role (W24.3); an absent property stays unchanged.
 *
 * @param name new name, unique ignoring case and accents; never {@code null}
 * @param permissions the new permissions; may be empty, {@code null} for none
 */
public record RoleChanges(Patch<String> name, Patch<Set<Permission>> permissions) {
}
