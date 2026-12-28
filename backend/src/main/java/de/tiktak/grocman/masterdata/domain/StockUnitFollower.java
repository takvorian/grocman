package de.tiktak.grocman.masterdata.domain;

import java.util.List;

/**
 * Converts the stock of products that get another stock unit (FM-U-6). The one bean is in the module that keeps the
 * stock; this module knows nothing of its entries.
 */
public interface StockUnitFollower {

    /**
     * Works out what the stock of the products is in their new units and locks it until the end of the transaction.
     * Nothing is written before {@link ConvertedStock#store}. The conversions that count are those of now: the units of
     * a product also decide which conversions its barcodes have (FM-P-4), so it must be called before the products
     * change. It needs a fixed number of queries, however many products and entries.
     *
     * @param changes products that have stock entries or bookings, locked by the caller
     * @return one result per change, in their order
     */
    List<ConvertedStock> convert(List<StockUnitChange> changes);
}
