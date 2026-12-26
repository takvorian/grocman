package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.masterdata.domain.ActionIcon;
import de.tiktak.grocman.masterdata.domain.TransitionDueMode;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A state transition of a product (FM-ST-1, W09.2).
 *
 * @param fromState the state before; absent: fresh
 * @param dueDays days from the day of the action; absent for {@code KEEP}
 * @param targetLocation where the stock goes; absent: it stays where it is
 * @param yieldFactor amount after the action per amount before
 */
public record TransitionResponse(Long id, Long version, Ref product, ActionRef action, @Nullable StateRef fromState,
        StateRef toState, TransitionDueMode dueMode, @Nullable Integer dueDays, @Nullable Ref targetLocation,
        BigDecimal yieldFactor) {

    /** An action with its symbol. */
    public record ActionRef(Long id, String name, ActionIcon icon) {
    }

    /** A state with the colour of its badge, {@code #RRGGBB}. */
    public record StateRef(Long id, String name, String color) {
    }
}
