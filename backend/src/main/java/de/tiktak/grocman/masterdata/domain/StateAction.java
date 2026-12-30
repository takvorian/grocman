package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * An action that is maintained for a product in one state (FM-ST-3).
 *
 * @param fromStateId the state it starts from; {@code null}: fresh
 */
public record StateAction(long productId, @Nullable Long fromStateId, long actionId, String name, ActionIcon icon) {
}
