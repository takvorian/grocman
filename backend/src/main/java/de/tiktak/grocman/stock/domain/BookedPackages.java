package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.CountedPackage;
import de.tiktak.grocman.masterdata.domain.StockPackages;
import de.tiktak.grocman.stock.persistence.CountedPackageRepository;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * An entry counts in the present stock unit of its product, a booking row in that of its time (FM-U-6): the amounts of
 * both are read with the package of the barcode, for the second unit and for the usage of a product.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class BookedPackages implements StockPackages {

    private final CountedPackageRepository packages;

    BookedPackages(CountedPackageRepository packages) {
        this.packages = packages;
    }

    @Override
    public Set<CountedPackage> countedWith(Collection<Long> barcodeIds) {
        Set<CountedPackage> counted = new HashSet<>(packages.findOfEntries(barcodeIds));
        counted.addAll(packages.findOfBookings(barcodeIds));
        return counted;
    }
}
