package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.RequiresPermission;
import de.tiktak.grocman.stock.domain.ProductFiguresService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The key figures of a product (W04.2). */
@RestController
@Tag(name = "stock-overview")
public class ProductFiguresController {

    private final ProductFiguresService figures;
    private final ProductFiguresMapper mapper;
    private final CurrentUser currentUser;

    public ProductFiguresController(ProductFiguresService figures, ProductFiguresMapper mapper,
            CurrentUser currentUser) {
        this.figures = figures;
        this.mapper = mapper;
        this.currentUser = currentUser;
    }

    @GetMapping(StockOverviewController.PATH + "/products/{productId}")
    @RequiresPermission(Permission.STOCK_READ)
    @Operation(operationId = "getProductFigures", summary = "The key figures of a product",
            description = "What is in stock, the average price, the last purchase, and what was used up in the last 30 "
                    + "days. All of the product itself: child products have figures of their own. What cannot be "
                    + "computed is absent, never 0. 404 for an unknown product.")
    public ProductFiguresResponse figures(@PathVariable long productId) {
        boolean seesPrices = currentUser.require().permissions().contains(Permission.MASTERDATA_READ);
        return mapper.toResponse(figures.of(productId, seesPrices));
    }
}
