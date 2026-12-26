package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.domain.Unit;
import de.tiktak.grocman.masterdata.domain.UnitFilter;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

/** Criteria of the unit list (W07.1). */
public final class UnitSpecifications {

    private static final String NORMALIZED_NAME = "normalizedName";
    private static final String NORMALIZED_ABBREVIATION = "normalizedAbbreviation";
    private static final String ACTIVE = "active";
    private static final String KIND = "kind";

    private UnitSpecifications() {
    }

    /**
     * The units matching every given filter. The search compares comparison keys ({@link UniqueNames}), so it ignores
     * case and accents the same way on every database.
     */
    public static Specification<Unit> matching(UnitFilter filter) {
        return (unit, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter.active() != null) {
                predicates.add(builder.equal(unit.get(ACTIVE), filter.active()));
            }
            if (filter.kind() != null) {
                predicates.add(builder.equal(unit.get(KIND), filter.kind()));
            }
            if (filter.search() != null && !filter.search().isBlank()) {
                String pattern = LikePatterns.containing(UniqueNames.comparisonKey(filter.search()));
                predicates.add(builder.or(
                        builder.like(unit.get(NORMALIZED_NAME), pattern, LikePatterns.ESCAPE),
                        builder.like(unit.get(NORMALIZED_ABBREVIATION), pattern, LikePatterns.ESCAPE)));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }
}
