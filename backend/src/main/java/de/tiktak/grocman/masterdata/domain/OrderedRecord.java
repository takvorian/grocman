package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import org.jspecify.annotations.Nullable;

/**
 * A {@link NamedRecord} with a description and a position in a list the user orders by dragging (locations W08.1,
 * stores W10.1, the default order of product groups FM-L-3). New records come last.
 */
@MappedSuperclass
public abstract class OrderedRecord extends NamedRecord {

    /** Longest description (column {@code description}). */
    public static final int DESCRIPTION_MAX_LENGTH = 500;

    @Column(length = DESCRIPTION_MAX_LENGTH)
    private @Nullable String description;

    @Column(nullable = false)
    private int sortOrder;

    protected OrderedRecord() {
    }

    protected OrderedRecord(String name, @Nullable String description, boolean active, int sortOrder) {
        super(name, active);
        this.description = optionalText(description);
        this.sortOrder = sortOrder;
    }

    /** Sets the description, trimmed; a blank one is stored as none. */
    public final void describe(@Nullable String newDescription) {
        this.description = optionalText(newDescription);
    }

    public @Nullable String getDescription() {
        return description;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public final void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }

    /** An optional free text as stored: trimmed, and {@code null} when nothing remains. */
    static @Nullable String optionalText(@Nullable String text) {
        if (text == null) {
            return null;
        }
        String trimmed = UniqueNames.displayName(text);
        return trimmed.isEmpty() ? null : trimmed;
    }
}
