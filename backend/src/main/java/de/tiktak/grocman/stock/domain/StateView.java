package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.State;
import org.jspecify.annotations.Nullable;

/** The state of a stock entry as a coloured badge (FM-ST-2). */
public record StateView(long id, String name, String color) {

    static @Nullable StateView of(@Nullable State state) {
        return state == null ? null : new StateView(state.getId(), state.getName(), state.getColor());
    }
}
