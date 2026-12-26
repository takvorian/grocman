package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.ProductPrice;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;

/** Criteria of the price history (FM-PR-6). */
public final class ProductPriceSpecifications {

    private static final String DATE = "priceDate";
    private static final String ID = "id";

    private ProductPriceSpecifications() {
    }

    /** The entries of a product matching every given filter; both days are inclusive. */
    public static Specification<ProductPrice> matching(long productId, @Nullable LocalDate from,
            @Nullable LocalDate to, @Nullable Long storeId) {
        return (price, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.equal(price.get("product").get(ID), productId));
            if (from != null) {
                predicates.add(builder.greaterThanOrEqualTo(price.get(DATE), from));
            }
            if (to != null) {
                predicates.add(builder.lessThanOrEqualTo(price.get(DATE), to));
            }
            if (storeId != null) {
                predicates.add(builder.equal(price.get("store").get(ID), storeId));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }
}
