package de.tiktak.grocman.common.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Paging parameters of a list endpoint (API-C-4). Declare it as {@code @ParameterObject PageQuery query} in the
 * controller, name the sort properties with {@link SortableFields} on the method and convert it with
 * {@link Paging#toPageable(PageQuery)}, which also validates it.
 *
 * @param page 0-based page number, default 0
 * @param size page size, default {@value Paging#DEFAULT_SIZE}, at most {@value Paging#MAX_SIZE}
 * @param sort {@code field,asc|desc}, repeatable; only fields the endpoint allows
 */
public record PageQuery(
        @Schema(description = "0-based page number.", defaultValue = "0", minimum = "0") Integer page,
        @Schema(description = "Page size.", defaultValue = "50", minimum = "1", maximum = "500") Integer size,
        @Schema(description = "Sort order field,asc|desc; repeatable.", example = "name,asc") List<String> sort) {
}
