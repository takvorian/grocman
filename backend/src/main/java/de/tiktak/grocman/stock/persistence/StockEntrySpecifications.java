package de.tiktak.grocman.stock.persistence;

import de.tiktak.grocman.stock.domain.StockEntry;
import de.tiktak.grocman.stock.domain.StockEntryFilter;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

/** Criteria of the list of stock entries. */
public final class StockEntrySpecifications {

    private static final String CONTENT = "content";
    private static final String ID = "id";
    private static final String CLOSED_AT = "closedAt";

    private StockEntrySpecifications() {
    }

    /** The entries matching every given filter. */
    public static Specification<StockEntry> matching(StockEntryFilter filter) {
        return (entry, _, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(filter.open() ? entry.get(CLOSED_AT).isNull() : entry.get(CLOSED_AT).isNotNull());
            if (filter.productId() != null) {
                predicates.add(builder.equal(entry.get("product").get(ID), filter.productId()));
            }
            if (filter.locationId() != null) {
                predicates.add(builder.equal(entry.get(CONTENT).get("location").get(ID), filter.locationId()));
            }
            if (filter.stateId() != null) {
                predicates.add(builder.equal(entry.get(CONTENT).get("state").get(ID), filter.stateId()));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }
}
