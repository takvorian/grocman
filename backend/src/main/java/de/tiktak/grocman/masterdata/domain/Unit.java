package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.domain.UnitKind;
import de.tiktak.grocman.common.text.UniqueNames;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A unit of measurement (FM-U, W07.1): name, plural, abbreviation, kind, decimal places shown, description and active
 * flag. Name and abbreviation are each unique ignoring case and accents ({@link UniqueNames}). A unit in use is only
 * deactivated, never deleted ({@link UnitService#delete}); an inactive unit is no longer offered for selection, but
 * amounts in it and its conversions keep working.
 */
@Entity
public class Unit extends BaseEntity {

    /** Longest name and plural (columns {@code unit.name}, {@code unit.name_plural}). */
    public static final int NAME_MAX_LENGTH = 100;
    /** Longest abbreviation (column {@code unit.abbreviation}). */
    public static final int ABBREVIATION_MAX_LENGTH = 20;
    /** Longest description (column {@code unit.description}). */
    public static final int DESCRIPTION_MAX_LENGTH = 500;
    /** Fewest decimal places shown. */
    public static final int MIN_DECIMALS = 0;
    /** Most decimal places shown (FM-U: 0–3). */
    public static final int MAX_DECIMALS = 3;
    /** Longest code of a shipped unit (column {@code unit.shipped_unit}). */
    static final int SHIPPED_UNIT_LENGTH = 30;
    private static final int KIND_LENGTH = 20;

    @Column(nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Column(nullable = false, length = UniqueNames.KEY_MAX_LENGTH)
    private String normalizedName;

    @Column(nullable = false, length = NAME_MAX_LENGTH)
    private String namePlural;

    /** Only for sorting: the beginning of the comparison key, which may be longer than the column. */
    @Column(nullable = false, length = UniqueNames.KEY_MAX_LENGTH)
    private String normalizedNamePlural;

    @Column(nullable = false, length = ABBREVIATION_MAX_LENGTH)
    private String abbreviation;

    @Column(nullable = false, length = UniqueNames.KEY_MAX_LENGTH)
    private String normalizedAbbreviation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = KIND_LENGTH)
    private UnitKind kind;

    @Column(nullable = false)
    private int decimals;

    @Column(length = DESCRIPTION_MAX_LENGTH)
    private @Nullable String description;

    @Column(nullable = false)
    private boolean active;

    @Enumerated(EnumType.STRING)
    @Column(length = SHIPPED_UNIT_LENGTH, updatable = false)
    private @Nullable ShippedUnit shippedUnit;

    protected Unit() {
    }

    /** A unit with the given state. */
    public Unit(UnitDraft draft) {
        store(draft);
    }

    /** A shipped unit (FM-U-7) with its stable code, named in the installation language (Q-I18N-7). */
    static Unit shipped(ShippedUnit shipped, UnitDraft draft) {
        Unit unit = new Unit(draft);
        unit.shippedUnit = shipped;
        return unit;
    }

    /** Replaces the state; names are trimmed ({@link UniqueNames#displayName}). */
    public void apply(UnitDraft draft) {
        store(draft);
    }

    private void store(UnitDraft draft) {
        this.name = UniqueNames.displayName(draft.name());
        this.normalizedName = UniqueNames.comparisonKey(draft.name());
        this.namePlural = UniqueNames.displayName(draft.namePlural());
        String pluralKey = UniqueNames.comparisonKey(draft.namePlural());
        this.normalizedNamePlural = pluralKey.substring(0, Math.min(pluralKey.length(), UniqueNames.KEY_MAX_LENGTH));
        this.abbreviation = UniqueNames.displayName(draft.abbreviation());
        this.normalizedAbbreviation = UniqueNames.comparisonKey(draft.abbreviation());
        this.kind = draft.kind();
        this.decimals = draft.decimals();
        this.description = draft.description();
        this.active = draft.active();
    }

    public String getName() {
        return name;
    }

    public String getNormalizedName() {
        return normalizedName;
    }

    public String getNamePlural() {
        return namePlural;
    }

    public String getAbbreviation() {
        return abbreviation;
    }

    public String getNormalizedAbbreviation() {
        return normalizedAbbreviation;
    }

    public UnitKind getKind() {
        return kind;
    }

    public int getDecimals() {
        return decimals;
    }

    public Optional<String> getDescription() {
        return Optional.ofNullable(description);
    }

    public boolean isActive() {
        return active;
    }

    /** The shipped unit this was created as, if any; it survives renames. */
    public Optional<ShippedUnit> getShippedUnit() {
        return Optional.ofNullable(shippedUnit);
    }
}
