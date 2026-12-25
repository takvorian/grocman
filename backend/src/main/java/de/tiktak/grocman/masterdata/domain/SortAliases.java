package de.tiktak.grocman.masterdata.domain;

import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Sorting by a name means sorting by its comparison key: the order is then the same on every database, whatever the
 * collation (D11).
 */
public final class SortAliases {

    private SortAliases() {
    }

    /** {@code pageable} with every sort property found in {@code aliases} replaced by its alias. */
    public static Pageable replace(Pageable pageable, Map<String, String> aliases) {
        Sort sort = Sort.by(pageable.getSort().stream()
                .map(order -> order.withProperty(aliases.getOrDefault(order.getProperty(), order.getProperty())))
                .toList());
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
    }

    /** Like {@link #replace}; records without a value of the sort property come last on every database. */
    public static Pageable replaceNullsLast(Pageable pageable, Map<String, String> aliases) {
        Pageable replaced = replace(pageable, aliases);
        Sort sort = Sort.by(replaced.getSort().stream().map(Sort.Order::nullsLast).toList());
        return PageRequest.of(replaced.getPageNumber(), replaced.getPageSize(), sort);
    }
}
