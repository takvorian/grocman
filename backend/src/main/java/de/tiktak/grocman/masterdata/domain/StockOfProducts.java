package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.api.ProductStockResponse;
import java.util.Optional;

/**
 * What is in stock of a product, for the answers of this module and of the labels (FM-QR-2). The one bean is in the
 * module that keeps the stock; this module knows nothing of its entries.
 */
public interface StockOfProducts {

    /** Empty when the signed-in user may not see the stock ({@code STOCK_READ}), or there is no such product. */
    Optional<ProductStockResponse> visibleStock(long productId);
}
