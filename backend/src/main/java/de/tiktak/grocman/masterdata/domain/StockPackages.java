package de.tiktak.grocman.masterdata.domain;

import java.util.Collection;
import java.util.Set;

/**
 * In which units the stock counts what was bought with a barcode (FM-P-4). The one bean is in the module that keeps the
 * stock; this module knows nothing of its entries.
 */
public interface StockPackages {

    /**
     * The units of the stock entries, open or used up, and of the bookings that belong to one of these barcodes. It
     * needs a fixed number of queries, however many barcodes and entries.
     *
     * @param barcodeIds not empty; the caller holds the locks of their products, so that no booking adds another one
     */
    Set<CountedPackage> countedWith(Collection<Long> barcodeIds);
}
