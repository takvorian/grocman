package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.masterdata.domain.ActionIcon;
import org.jspecify.annotations.Nullable;

/**
 * An action (W09.1).
 *
 * @param icon symbol, labelled {@code common.enum.ActionIcon.<VALUE>}
 * @param defaultState the state proposed as result; absent for none
 */
public record ActionResponse(Long id, Long version, String name, ActionIcon icon, @Nullable Ref defaultState,
        Boolean active, ActionUsageResponse usage) {
}
