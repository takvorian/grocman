package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.text.UniqueNames;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A container type (FM-CT-1, W08.4): a master record with an empty weight that stands for all containers of the same
 * build; single containers are not tracked. The name is unique ignoring case and accents; the capacity is optional,
 * amount and unit together.
 */
@Entity
public class ContainerType extends BaseEntity {

    /** Longest name (column {@code container_type.name}). */
    public static final int NAME_MAX_LENGTH = 100;
    /** Longest note (column {@code container_type.note}). */
    public static final int NOTE_MAX_LENGTH = 500;

    @Column(nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Column(nullable = false, length = UniqueNames.KEY_MAX_LENGTH)
    private String normalizedName;

    /** Empty weight in grams. */
    @Column(nullable = false, precision = 15, scale = UnitConverter.AMOUNT_SCALE)
    private BigDecimal tareWeight;

    @Column(precision = 15, scale = UnitConverter.AMOUNT_SCALE)
    private @Nullable BigDecimal capacityAmount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "capacity_unit_id")
    private @Nullable Unit capacityUnit;

    @Column(length = NOTE_MAX_LENGTH)
    private @Nullable String note;

    @Column(nullable = false)
    private int sortOrder;

    @Column(nullable = false)
    private boolean active;

    protected ContainerType() {
    }

    /** A container type at position {@code sortOrder}. */
    public ContainerType(int sortOrder) {
        this.sortOrder = sortOrder;
    }

    /**
     * Replaces the state.
     *
     * @param capacityUnit the unit {@code draft.capacityUnitId()} names, {@code null} without capacity
     */
    public void change(ContainerTypeDraft draft, @Nullable Unit capacityUnit) {
        this.name = UniqueNames.displayName(draft.name());
        this.normalizedName = UniqueNames.comparisonKey(draft.name());
        this.tareWeight = asStored(draft.tareWeight());
        this.capacityAmount = draft.capacityAmount() == null ? null : asStored(draft.capacityAmount());
        this.capacityUnit = capacityUnit;
        this.note = draft.note();
        this.active = draft.active();
    }

    /** Amounts with exactly the decimal places of the column, as the database returns them. */
    private static BigDecimal asStored(BigDecimal amount) {
        return amount.setScale(UnitConverter.AMOUNT_SCALE, RoundingMode.UNNECESSARY);
    }

    public String getName() {
        return name;
    }

    public String getNormalizedName() {
        return normalizedName;
    }

    public BigDecimal getTareWeight() {
        return tareWeight;
    }

    public Optional<BigDecimal> getCapacityAmount() {
        return Optional.ofNullable(capacityAmount);
    }

    public Optional<Unit> getCapacityUnit() {
        return Optional.ofNullable(capacityUnit);
    }

    public Optional<String> getNote() {
        return Optional.ofNullable(note);
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }

    public boolean isActive() {
        return active;
    }
}
