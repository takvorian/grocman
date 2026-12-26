package archfixture.api;

import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.SortableFields;
import org.springframework.web.bind.annotation.GetMapping;

/** Sortable fields of list endpoints (M1-B0 (3)): three violations, two correct methods. */
public class ListEndpoints {

    @GetMapping("/undeclared")
    public void pagedWithoutSortableFields(PageQuery query) {
        // fixture: violation (PageQuery without @SortableFields)
    }

    @GetMapping("/unpaged")
    @SortableFields("name")
    public void sortableFieldsWithoutPageQuery() {
        // fixture: violation (@SortableFields without PageQuery)
    }

    @SortableFields("name")
    public void sortableFieldsOutsideAnEndpoint(PageQuery query) {
        // fixture: violation (not an endpoint)
    }

    @GetMapping("/paged")
    @SortableFields({"name", "id"})
    public void paged(PageQuery query) {
        // fixture: correct
    }

    @GetMapping("/plain")
    public void plain() {
        // fixture: correct
    }
}
