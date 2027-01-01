package de.tiktak.grocman.importing.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Reads the lists of other modules as a whole, page by page. */
final class MasterRecords {

    private static final int PAGE_SIZE = 500;

    private MasterRecords() {
    }

    static <V> List<V> all(Function<Pageable, Page<V>> list) {
        List<V> all = new ArrayList<>();
        Pageable next = PageRequest.of(0, PAGE_SIZE, Sort.by("id"));
        while (true) {
            Page<V> page = list.apply(next);
            all.addAll(page.getContent());
            if (!page.hasNext()) {
                return all;
            }
            next = next.next();
        }
    }
}
