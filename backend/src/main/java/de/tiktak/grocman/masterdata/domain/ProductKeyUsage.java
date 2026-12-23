package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.key.domain.KeyUsageCounter;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Reports the tags of products to the key module (FM-K-3, FM-K-4): a key on a product is only deactivated. */
@Component
class ProductKeyUsage implements KeyUsageCounter {

    private final ProductRepository products;

    ProductKeyUsage(ProductRepository products) {
        this.products = products;
    }

    @Override
    public Map<Long, Long> countUses(Collection<Long> keyIds) {
        return products.countByKeys(keyIds).stream().collect(Collectors.toMap(UsageCount::id, UsageCount::count));
    }

    @Override
    public Set<String> foreignKeys() {
        return Set.of(ProductService.TAG_FOREIGN_KEY);
    }
}
