package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * An action as entered (W09.1).
 *
 * @param defaultStateId the state proposed as result of the action; none when {@code null}
 */
public record ActionDraft(String name, ActionIcon icon, @Nullable Long defaultStateId, boolean active) {
}
