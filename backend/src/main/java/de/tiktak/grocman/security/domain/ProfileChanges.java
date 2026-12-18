package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.api.Patch;

/**
 * Changes of the own profile (API-AUTH {@code PATCH /me}, W23.5); an absent property stays unchanged.
 *
 * @param displayName new display name; cannot be cleared
 * @param email new e-mail address, {@code null} clears it
 * @param language new preferred language (BCP-47 tag of a language texts exist in), {@code null} clears it
 */
public record ProfileChanges(Patch<String> displayName, Patch<String> email, Patch<String> language) {
}
