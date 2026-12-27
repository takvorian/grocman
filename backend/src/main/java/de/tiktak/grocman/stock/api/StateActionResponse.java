package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.masterdata.domain.ActionIcon;

/** An action that can change the state of a stock entry (FM-ST-3), with its symbol. */
public record StateActionResponse(Long id, String name, ActionIcon icon) {
}
