package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.ProductFilter;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;

/** The filter of the product list as a query (W03 to W06). */
public final class ProductSpecifications {

    private static final String PARENT = "parentProduct";

    private ProductSpecifications() {
    }

    public static Specification<Product> matching(ProductFilter filter) {
        Specification<Product> byName = RecordFilters.matching(filter.text(), filter.active(), Map.of());
        return byName.and((root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter.kind() != null) {
                predicates.add(builder.equal(root.get("kind"), filter.kind()));
            }
            if (filter.stockTracked() != null) {
                predicates.add(builder.equal(root.get("behaviour").get("stockTracked"), filter.stockTracked()));
            }
            if (filter.topLevel() != null) {
                predicates.add(filter.topLevel() ? builder.isNull(root.get(PARENT))
                        : builder.isNotNull(root.get(PARENT)));
            }
            if (filter.keyId() != null) {
                predicates.add(builder.isMember(filter.keyId(), root.<Set<Long>>get("keyIds")));
            }
            addReference(predicates, root, builder, "productGroup", filter.productGroupId());
            addReference(predicates, root, builder, PARENT, filter.parentProductId());
            addReference(predicates, root, builder, "defaultLocation", filter.locationId());
            addReference(predicates, root, builder, "defaultStore", filter.storeId());
            return builder.and(predicates.toArray(Predicate[]::new));
        });
    }

    private static void addReference(List<Predicate> predicates, Root<Product> root, CriteriaBuilder builder,
            String attribute, @Nullable Long id) {
        if (id != null) {
            predicates.add(builder.equal(root.get(attribute).get("id"), id));
        }
    }
}
