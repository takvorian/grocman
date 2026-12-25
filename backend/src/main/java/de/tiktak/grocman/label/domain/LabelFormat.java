package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.masterdata.domain.NamedRecord;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;

/**
 * A label format (FM-QR-5): a sheet of adhesive labels or plain paper for cutting. "System" only tells that it was
 * shipped: its margins must be correctable for the user's printer, so it can be changed and deleted like any other.
 */
@Entity
public class LabelFormat extends NamedRecord {

    @Embedded
    private LabelSpec spec;

    /** Column {@code is_system}: {@code system} is a reserved word in MariaDB and MySQL. */
    @Column(name = "is_system", nullable = false, updatable = false)
    private boolean system;

    protected LabelFormat() {
    }

    private LabelFormat(LabelFormatDraft draft, boolean system) {
        super(draft.name(), draft.active());
        this.spec = draft.spec().asStored();
        this.system = system;
    }

    /** A format of the user; the draft has been checked. */
    static LabelFormat ofUser(LabelFormatDraft draft) {
        return new LabelFormat(draft, false);
    }

    static LabelFormat shipped(LabelFormatDraft draft) {
        return new LabelFormat(draft, true);
    }

    void change(LabelFormatDraft draft) {
        rename(draft.name());
        setActive(draft.active());
        spec = draft.spec().asStored();
    }

    public LabelSpec getSpec() {
        return spec;
    }

    public boolean isSystem() {
        return system;
    }
}
