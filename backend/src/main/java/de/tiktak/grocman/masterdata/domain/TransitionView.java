package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A state transition as read after the transaction (W09.2).
 *
 * @param fromState {@code null}: fresh
 * @param targetLocation {@code null}: the location stays
 */
public record TransitionView(long id, long version, RecordRef product, ActionRef action, @Nullable StateRef fromState,
        StateRef toState, TransitionDueMode dueMode, @Nullable Integer dueDays, @Nullable LocationRef targetLocation,
        BigDecimal yieldFactor) {

    /** An action with its symbol. */
    public record ActionRef(long id, String name, ActionIcon icon, boolean active) {
    }

    /** A state with the colour of its badge, {@code #RRGGBB}. */
    public record StateRef(long id, String name, String color, boolean active) {

        private static StateRef of(State state) {
            return new StateRef(state.getId(), state.getName(), state.getColor(), state.isActive());
        }
    }

    /** Where the stock goes. */
    public record LocationRef(long id, String name, boolean active) {

        private static LocationRef of(Location location) {
            return new LocationRef(location.getId(), location.getName(), location.isActive());
        }
    }

    static TransitionView of(ProductTransition transition) {
        Action action = transition.getAction();
        State from = transition.getFromState();
        Location location = transition.getTargetLocation();
        return new TransitionView(transition.getId(), transition.getVersion(), RecordRef.of(transition.getProduct()),
                new ActionRef(action.getId(), action.getName(), action.getIcon(), action.isActive()),
                from == null ? null : StateRef.of(from), StateRef.of(transition.getToState()),
                transition.getDueMode(), transition.getDueDays(),
                location == null ? null : LocationRef.of(location), transition.getYieldFactor());
    }
}
