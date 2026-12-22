package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * An action as read after the transaction (W09.1).
 *
 * @param defaultState the state proposed as result; none when {@code null}
 * @param uses transitions and other uses
 */
public record ActionView(long id, long version, String name, ActionIcon icon, @Nullable RecordRef defaultState,
        boolean active, UseCounts uses) {

    static ActionView of(Action action, UseCounts uses) {
        State state = action.getDefaultState();
        return new ActionView(action.getId(), action.getVersion(), action.getName(), action.getIcon(),
                state == null ? null : RecordRef.of(state), action.isActive(), uses);
    }
}
