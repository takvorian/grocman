package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.PageQuery;
import java.util.List;

/** The order of a master data list when the client asks for none. */
final class SortDefaults {

    private SortDefaults() {
    }

    /** {@code query}, sorted by {@code field} unless it names a sort order itself. */
    static PageQuery orDefault(PageQuery query, String field) {
        return query.sort() == null || query.sort().isEmpty()
                ? new PageQuery(query.page(), query.size(), List.of(field))
                : query;
    }
}
