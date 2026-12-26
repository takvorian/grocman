package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.domain.NamedRecord;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;

/**
 * Filters of the master data lists (Q-UX-2). The search compares comparison keys ({@link UniqueNames}) with
 * {@code LIKE} ({@link LikePatterns}): it ignores case and accents the same on every database
 * (D11), and {@code %} and {@code _} are no wildcards.
 */
public final class RecordFilters {

    private static final String NORMALIZED_NAME = "normalizedName";
    private static final String ACTIVE = "active";

    private RecordFilters() {
    }

    /**
     * Records whose name contains {@code text} (ignoring case and accents), whose active flag is {@code active}, and
     * whose attributes have the given values; {@code null} (also as attribute value) or blank means "any".
     */
    public static <T extends NamedRecord> Specification<T> matching(@Nullable String text, @Nullable Boolean active,
            Map<String, ?> attributes) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            String key = text == null ? "" : UniqueNames.comparisonKey(text);
            if (!key.isEmpty()) {
                predicates.add(builder.like(root.get(NORMALIZED_NAME), LikePatterns.containing(key),
                        LikePatterns.ESCAPE));
            }
            if (active != null) {
                predicates.add(builder.equal(root.get(ACTIVE), active));
            }
            attributes.forEach((attribute, value) -> {
                if (value != null) {
                    predicates.add(builder.equal(root.get(attribute), value));
                }
            });
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }
}
