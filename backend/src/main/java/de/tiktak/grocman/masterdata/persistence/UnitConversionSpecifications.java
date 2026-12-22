package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.ConversionFilter;
import de.tiktak.grocman.masterdata.domain.UnitConversion;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

/** Criteria of the conversion list (W07.2, W07.3). */
public final class UnitConversionSpecifications {

    private static final String SCOPE_TYPE = "scopeType";
    private static final String LOW_UNIT_ID = "lowUnitId";
    private static final String HIGH_UNIT_ID = "highUnitId";

    private UnitConversionSpecifications() {
    }

    /** The conversions matching every given filter. */
    public static Specification<UnitConversion> matching(ConversionFilter filter) {
        return (conversion, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter.scope() != null) {
                predicates.add(builder.equal(conversion.get(SCOPE_TYPE), filter.scope()));
            }
            if (filter.unitId() != null) {
                predicates.add(builder.or(builder.equal(conversion.get(LOW_UNIT_ID), filter.unitId()),
                        builder.equal(conversion.get(HIGH_UNIT_ID), filter.unitId())));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }
}
