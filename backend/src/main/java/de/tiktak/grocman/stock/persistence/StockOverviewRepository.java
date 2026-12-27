package de.tiktak.grocman.stock.persistence;

import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.stock.domain.OpenEntry;
import de.tiktak.grocman.stock.domain.StockEntry;
import de.tiktak.grocman.stock.domain.StockedProduct;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The reads of the stock overview (FM-S-5): one query each, however many entries and products. */
public interface StockOverviewRepository extends Repository<StockEntry, Long> {

    /** Every entry in stock. */
    @Query("select new de.tiktak.grocman.stock.domain.OpenEntry(e.id, e.product.id, e.content.state.id, l.id, l.type, "
            + "l.normalizedName, e.content.store.id, e.content.amount, e.content.dueDate, e.content.chillFrom, "
            + "e.content.opened, e.content.pricePerUnit, e.content.productBarcodeId) "
            + "from StockEntry e join e.content.location l where e.closedAt is null")
    List<OpenEntry> findOpenEntries();

    /** Every product, in stock or not. */
    @Query("select new de.tiktak.grocman.stock.domain.StockedProduct(p.id, p.normalizedName, p.kind, p.active, "
            + "p.behaviour.stockTracked, p.behaviour.openedCountsAsMissing, p.amounts.minStockAmount, "
            + "p.shelfLife.dueType, p.parentProduct.id, p.stockUnit.id, g.id, g.normalizedName) "
            + "from Product p left join p.productGroup g")
    List<StockedProduct> findProducts();

    /** The products with at least one of these tags (FM-K-4). */
    @Query("select distinct p.id from Product p join p.keyIds k where k in :keyIds")
    Set<Long> findProductIdsByTags(@Param("keyIds") Collection<Long> keyIds);

    /** The products with everything a row of the overview shows of them. */
    @Query("select p from Product p join fetch p.stockUnit left join fetch p.purchaseUnit "
            + "left join fetch p.consumeUnit left join fetch p.productGroup left join fetch p.keyIds "
            + "where p.id in :ids")
    List<Product> findProductsWithReferences(@Param("ids") Collection<Long> ids);
}
