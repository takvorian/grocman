package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.text.UniqueNames;
import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.util.UUID;

/**
 * A master record with a unique name and an active flag: locations, stores, product groups, states and actions
 * (FM-L, FM-ST). The name is unique ignoring case and accents ({@link UniqueNames}, column {@code normalized_name});
 * a record in use is deactivated, not deleted (FM conventions). Like every entity it has no {@code final} method, or
 * Hibernate could not build proxies and would load every reference to it at once.
 */
@MappedSuperclass
public abstract class NamedRecord extends BaseEntity {

    /** Longest name (column {@code name}). */
    public static final int NAME_MAX_LENGTH = 100;
    private static final String RELEASED_KEY = "{released}";
    private static final String PREVIEWED_KEY = "{previewed}";

    @Column(nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Column(nullable = false, length = UniqueNames.KEY_MAX_LENGTH)
    private String normalizedName;

    @Column(nullable = false)
    private boolean active;

    protected NamedRecord() {
    }

    protected NamedRecord(String name, boolean active) {
        storeName(name);
        this.active = active;
    }

    /** Sets the name (trimmed) and its comparison key; the caller has validated it. */
    public void rename(String newName) {
        storeName(newName);
    }

    /**
     * Gives up the name for another record that takes it in the same transaction; {@link #rename} must follow. No name
     * has this comparison key: a brace in a name is escaped.
     */
    void releaseName() {
        normalizedName = RELEASED_KEY + getId();
    }

    /**
     * For a new record that is saved for a preview and taken back: it claims no name, so nobody who saves one waits
     * for the preview or is refused because of it. The caller has checked that the name is free.
     */
    void claimNoName() {
        normalizedName = PREVIEWED_KEY + UUID.randomUUID();
    }

    private void storeName(String newName) {
        this.name = UniqueNames.displayName(newName);
        this.normalizedName = UniqueNames.comparisonKey(newName);
    }

    public String getName() {
        return name;
    }

    public String getNormalizedName() {
        return normalizedName;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
