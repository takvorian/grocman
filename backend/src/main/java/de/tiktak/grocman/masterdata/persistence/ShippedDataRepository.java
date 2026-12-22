package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.ShippedData;
import de.tiktak.grocman.masterdata.domain.ShippedDataSet;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShippedDataRepository extends JpaRepository<ShippedData, Long> {

    /** Whether the data set has been created (Q-I18N-7: first installation done). */
    boolean existsByDataSet(ShippedDataSet dataSet);
}
