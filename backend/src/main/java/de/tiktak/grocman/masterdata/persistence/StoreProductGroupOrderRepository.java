package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.StoreProductGroupOrder;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StoreProductGroupOrderRepository extends JpaRepository<StoreProductGroupOrder, Long> {

    List<StoreProductGroupOrder> findByStoreId(long storeId);

    List<StoreProductGroupOrder> findByProductGroupId(long productGroupId);

    /**
     * The stores whose own order has a position for the product group: only their ids, so that the caller can lock the
     * stores before it loads a row (a row loaded before the lock may be deleted while the caller waits).
     */
    @Query("select distinct o.store.id from StoreProductGroupOrder o where o.productGroup.id = :productGroupId")
    List<Long> findStoreIdsByProductGroupId(@Param("productGroupId") long productGroupId);
}
