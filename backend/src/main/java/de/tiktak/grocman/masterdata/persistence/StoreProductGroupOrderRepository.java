package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.StoreProductGroupOrder;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoreProductGroupOrderRepository extends JpaRepository<StoreProductGroupOrder, Long> {

    List<StoreProductGroupOrder> findByStoreId(long storeId);

    List<StoreProductGroupOrder> findByProductGroupId(long productGroupId);
}
