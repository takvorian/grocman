package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.domain.ProductTransition;
import de.tiktak.grocman.masterdata.domain.TransitionFilter;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

/** Criteria of the list of state transitions (W09.2). */
public final class ProductTransitionSpecifications {

    private static final String PRODUCT = "product";
    private static final String ID = "id";

    private ProductTransitionSpecifications() {
    }

    /** The transitions matching every given filter. */
    public static Specification<ProductTransition> matching(TransitionFilter filter) {
        return (transition, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            String key = filter.text() == null ? "" : UniqueNames.comparisonKey(filter.text());
            if (!key.isEmpty()) {
                predicates.add(builder.like(transition.get(PRODUCT).get("normalizedName"),
                        LikePatterns.containing(key), LikePatterns.ESCAPE));
            }
            if (filter.productId() != null) {
                predicates.add(builder.equal(transition.get(PRODUCT).get(ID), filter.productId()));
            }
            if (filter.actionId() != null) {
                predicates.add(builder.equal(transition.get("action").get(ID), filter.actionId()));
            }
            if (filter.stateId() != null) {
                predicates.add(builder.or(builder.equal(transition.get("fromState").get(ID), filter.stateId()),
                        builder.equal(transition.get("toState").get(ID), filter.stateId())));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }
}
