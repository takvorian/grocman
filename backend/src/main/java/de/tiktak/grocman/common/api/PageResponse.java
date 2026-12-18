package de.tiktak.grocman.common.api;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** Body of every list endpoint (API-C-4): one page of {@code content}, 0-based {@code page}, and the total count. */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements) {

    public PageResponse {
        content = List.copyOf(content);
    }

    /** Wraps a page whose content already consists of response DTOs. */
    public static <T> PageResponse<T> of(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements());
    }

    /** Maps a page of entities (or domain objects) to response DTOs. */
    public static <E, T> PageResponse<T> of(Page<E> page, Function<? super E, ? extends T> mapper) {
        return of(page.map(mapper));
    }
}
