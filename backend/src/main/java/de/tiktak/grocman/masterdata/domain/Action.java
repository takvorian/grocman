package de.tiktak.grocman.masterdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import org.jspecify.annotations.Nullable;

/**
 * An action that changes the state of stock, e.g. "cook" (FM-ST-1, W09.1): name, symbol from a fixed selection, the
 * state it usually leads to (a proposal for the transitions of products) and active flag.
 */
@Entity
public class Action extends NamedRecord {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ActionIcon icon;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "default_state_id")
    private @Nullable State defaultState;

    protected Action() {
    }

    public Action(String name, ActionIcon icon, @Nullable State defaultState, boolean active) {
        super(name, active);
        this.icon = icon;
        this.defaultState = defaultState;
    }

    /** Replaces everything the user edits (W09.1). */
    public void apply(String newName, ActionIcon newIcon, @Nullable State newDefaultState, boolean newActive) {
        rename(newName);
        icon = newIcon;
        defaultState = newDefaultState;
        setActive(newActive);
    }

    public ActionIcon getIcon() {
        return icon;
    }

    public @Nullable State getDefaultState() {
        return defaultState;
    }
}
