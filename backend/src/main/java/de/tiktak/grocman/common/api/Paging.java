package de.tiktak.grocman.common.api;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

/** Converts {@link PageQuery} into a Spring {@link Pageable} and validates it (API-C-4). */
public final class Paging {

    public static final int DEFAULT_SIZE = 50;
    public static final int MAX_SIZE = 500;
    static final String PAGE = "page";
    static final String SIZE = "size";
    static final String SORT = "sort";
    /** Always the last sort criterion, so that equal values keep a stable order across pages. */
    static final String ID = "id";

    private Paging() {
    }

    /**
     * Validates the query of the list endpoint handling the current request and returns the {@link Pageable}. The
     * endpoint names its sort properties with {@link SortableFields} on its controller method.
     *
     * @throws ValidationException 400 {@code VALIDATION_FAILED} for a page outside 0 … (offset fits an int), a size
     *     outside 1 … {@value #MAX_SIZE}, or a sort field the endpoint does not list
     * @throws IllegalStateException outside a request to a controller method with {@link SortableFields} (a
     *     programming error)
     */
    public static Pageable toPageable(PageQuery query) {
        return toPageable(query, sortableFieldsOfCurrentHandler());
    }

    /**
     * The sort properties a controller method declares with {@link SortableFields}, in the declared order; empty
     * without it. The only place that reads the annotation.
     */
    static List<String> sortableFields(HandlerMethod handler) {
        SortableFields declared = handler.getMethodAnnotation(SortableFields.class);
        return declared == null ? List.of() : List.of(declared.value());
    }

    private static Set<String> sortableFieldsOfCurrentHandler() {
        Object handler = RequestContextHolder.currentRequestAttributes()
                .getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        List<String> fields = handler instanceof HandlerMethod method ? sortableFields(method) : List.of();
        if (fields.isEmpty()) {
            throw new IllegalStateException("A list endpoint needs @SortableFields on its controller method");
        }
        return Set.copyOf(fields);
    }

    /**
     * Validates the query and returns the {@link Pageable}.
     *
     * @param sortableFields the properties this endpoint may be sorted by
     */
    static Pageable toPageable(PageQuery query, Set<String> sortableFields) {
        List<FieldViolation> violations = new ArrayList<>();
        int page = query.page() == null ? 0 : query.page();
        int size = query.size() == null ? DEFAULT_SIZE : query.size();
        if (size < 1) {
            violations.add(new FieldViolation(SIZE, ErrorCodes.FIELD_MIN, 1));
        } else if (size > MAX_SIZE) {
            violations.add(new FieldViolation(SIZE, ErrorCodes.FIELD_MAX, MAX_SIZE));
        }
        if (page < 0) {
            violations.add(new FieldViolation(PAGE, ErrorCodes.FIELD_MIN, 0));
        } else if (size >= 1 && page > maxPage(size)) {
            violations.add(new FieldViolation(PAGE, ErrorCodes.FIELD_MAX, maxPage(size)));
        }
        Sort sort = toSort(query.sort(), sortableFields, violations);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return PageRequest.of(page, size, sort);
    }

    /** The database offset {@code page * size} (plus one page) must fit into an int. */
    private static int maxPage(int size) {
        return Integer.MAX_VALUE / size - 1;
    }

    /**
     * Parses {@code sort} values. Spring splits a single {@code sort=name,desc} at the comma into two values, so all
     * values are split into tokens and a token {@code asc}/{@code desc} applies to the field before it.
     */
    private static Sort toSort(List<String> values, Set<String> sortableFields, List<FieldViolation> violations) {
        List<String> tokens = values == null ? List.of() : values.stream()
                .flatMap(value -> Arrays.stream(value.split(",")))
                .map(String::strip)
                .filter(token -> !token.isEmpty())
                .toList();
        List<Sort.Order> orders = new ArrayList<>();
        for (int i = 0; i < tokens.size(); i++) {
            String field = tokens.get(i);
            Sort.Direction direction = Sort.Direction.ASC;
            if (i + 1 < tokens.size() && isDirection(tokens.get(i + 1))) {
                direction = Sort.Direction.fromString(tokens.get(++i));
            }
            if (sortableFields.contains(field)) {
                orders.add(new Sort.Order(direction, field));
            } else {
                violations.add(new FieldViolation(SORT, ErrorCodes.FIELD_NOT_SORTABLE, field));
            }
        }
        if (orders.stream().noneMatch(order -> order.getProperty().equals(ID))) {
            orders.add(Sort.Order.asc(ID));
        }
        return Sort.by(orders);
    }

    private static boolean isDirection(String token) {
        String lower = token.toLowerCase(Locale.ROOT);
        return "asc".equals(lower) || "desc".equals(lower);
    }
}
