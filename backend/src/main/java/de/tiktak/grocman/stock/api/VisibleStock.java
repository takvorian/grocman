package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.ProductStockResponse;
import de.tiktak.grocman.masterdata.domain.StockOfProducts;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.stock.domain.ProductStockService;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** The stock in answers of other modules, for users who may see it. */
@Component
class VisibleStock implements StockOfProducts {

    private final ProductStockService stocks;
    private final CurrentUser currentUser;

    VisibleStock(ProductStockService stocks, CurrentUser currentUser) {
        this.stocks = stocks;
        this.currentUser = currentUser;
    }

    @Override
    public Optional<ProductStockResponse> visibleStock(long productId) {
        return currentUser.require().permissions().contains(Permission.STOCK_READ)
                ? stocks.find(productId).map(StockMapper::toResponse) : Optional.empty();
    }
}
