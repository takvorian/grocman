package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.validation.Colors;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;

/**
 * A state of stock entries, e.g. "cooked" (FM-ST-1, W09.1): name, colour, active flag. Shown as "product, state"
 * (FM-ST-2).
 */
@Entity
public class State extends NamedRecord {

    @Column(nullable = false, length = Colors.LENGTH)
    private String color;

    protected State() {
    }

    public State(StateDraft draft) {
        super(draft.name(), draft.active());
        this.color = Colors.normalize(draft.color());
    }

    /** Replaces everything the user edits (W09.1). */
    public void apply(StateDraft draft) {
        rename(draft.name());
        color = Colors.normalize(draft.color());
        setActive(draft.active());
    }

    public String getColor() {
        return color;
    }
}
