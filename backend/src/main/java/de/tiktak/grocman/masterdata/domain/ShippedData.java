package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/**
 * Marks a set of shipped master data as created (Q-I18N-7). Shipped units may be deleted like any other unit, so
 * their existence cannot prove the first installation; this row does, and it is never deleted. Its unique data set
 * also separates instances that install at the same time.
 */
@Entity
public class ShippedData extends BaseEntity {

    private static final int DATA_SET_LENGTH = 30;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, unique = true, length = DATA_SET_LENGTH, updatable = false)
    private ShippedDataSet dataSet;

    protected ShippedData() {
    }

    ShippedData(ShippedDataSet dataSet) {
        this.dataSet = dataSet;
    }

    public ShippedDataSet getDataSet() {
        return dataSet;
    }
}
