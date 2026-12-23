package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.masterdata.persistence.ShippedDataRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * For the bootstraps of other modules whose shipped records may be deleted (Q-I18N-7): tells the first installation
 * from later starts ({@link ShippedData}).
 */
@Service
public class ShippedDataMarkers {

    private final ShippedDataRepository shippedData;

    ShippedDataMarkers(ShippedDataRepository shippedData) {
        this.shippedData = shippedData;
    }

    /**
     * Marks {@code dataSet} as created, in the transaction that creates it. Of several instances installing at once
     * only one can commit; the unique constraint refuses the others.
     *
     * @return {@code false} when it was created before: nothing is to be done
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean markCreated(ShippedDataSet dataSet) {
        if (shippedData.existsByDataSet(dataSet)) {
            return false;
        }
        shippedData.saveAndFlush(new ShippedData(dataSet));
        return true;
    }
}
