package de.tiktak.grocman.masterdata.domain;

/**
 * A state as read after the transaction (W09.1).
 *
 * @param color {@code #RRGGBB} in upper case
 * @param uses stock entries, actions, transitions and other uses
 */
public record StateView(long id, long version, String name, String color, boolean active, UseCounts uses) {

    static StateView of(State state, UseCounts uses) {
        return new StateView(state.getId(), state.getVersion(), state.getName(), state.getColor(), state.isActive(),
                uses);
    }
}
