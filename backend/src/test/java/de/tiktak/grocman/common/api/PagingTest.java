package de.tiktak.grocman.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

/** API-C-4: page, size (default 50, at most 500), sort against a whitelist; page envelope. */
class PagingTest {

    private static final Set<String> SORTABLE = Set.of("name", "id");

    @Test
    void defaults_firstPageOf50Unsorted() {
        Pageable pageable = Paging.toPageable(new PageQuery(null, null, null), SORTABLE);

        assertThat(pageable).isEqualTo(PageRequest.of(0, 50, Sort.by("id")));
    }

    @Test // L2: id is always the last criterion, so equal values keep their order across pages
    void sort_endsWithIdForAStableOrder() {
        assertThat(Paging.toPageable(new PageQuery(0, 10, List.of("name,desc")), SORTABLE).getSort())
                .isEqualTo(Sort.by(Sort.Order.desc("name"), Sort.Order.asc("id")));
        assertThat(Paging.toPageable(new PageQuery(0, 10, List.of("id,desc", "name")), SORTABLE).getSort())
                .isEqualTo(Sort.by(Sort.Order.desc("id"), Sort.Order.asc("name")));
    }

    @Test // F2: page * size must fit the database offset (int)
    void pageBeyondIntOffset_isRejected() {
        int maxPage = Integer.MAX_VALUE / 500 - 1;
        assertThat(Paging.toPageable(new PageQuery(maxPage, 500, null), SORTABLE).getOffset())
                .isLessThan(Integer.MAX_VALUE);
        assertThatThrownBy(() -> Paging.toPageable(new PageQuery(Integer.MAX_VALUE, 500, null), SORTABLE))
                .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getViolations())
                        .containsExactly(new FieldViolation(Paging.PAGE, ErrorCodes.FIELD_MAX, maxPage)));
    }

    @Test
    void sort_acceptsSplitAndUnsplitValues() {
        Sort expected = Sort.by(Sort.Order.desc("name"), Sort.Order.asc("id"));

        assertThat(Paging.toPageable(new PageQuery(2, 500, List.of("name,desc", "id")), SORTABLE))
                .isEqualTo(PageRequest.of(2, 500, expected));
        assertThat(Paging.toPageable(new PageQuery(0, 1, List.of("name", "DESC", "id", "asc", " ")), SORTABLE)
                .getSort()).isEqualTo(expected);
    }

    @Test
    void invalidValues_areReportedTogether() {
        assertThatThrownBy(() -> Paging.toPageable(new PageQuery(-1, 501, List.of("secret,asc")), SORTABLE))
                .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getViolations()).containsExactly(
                        new FieldViolation(Paging.SIZE, ErrorCodes.FIELD_MAX, Paging.MAX_SIZE),
                        new FieldViolation(Paging.PAGE, ErrorCodes.FIELD_MIN, 0),
                        new FieldViolation(Paging.SORT, ErrorCodes.FIELD_NOT_SORTABLE, "secret")));
        assertThatThrownBy(() -> Paging.toPageable(new PageQuery(0, 0, null), SORTABLE))
                .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getViolations())
                        .containsExactly(new FieldViolation(Paging.SIZE, ErrorCodes.FIELD_MIN, 1)));
    }

    @Test // M1-B0 (3): the sort properties come from @SortableFields of the controller method handling the request
    void sortableFields_comeFromTheHandlerOfTheRequest() throws NoSuchMethodException {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE,
                new HandlerMethod(new Endpoints(), Endpoints.class.getMethod("list", PageQuery.class)));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            assertThat(Paging.toPageable(new PageQuery(null, null, List.of("code,desc"))).getSort())
                    .isEqualTo(Sort.by(Sort.Order.desc("code"), Sort.Order.asc("id")));
            assertThatThrownBy(() -> Paging.toPageable(new PageQuery(null, null, List.of("name"))))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getViolations())
                            .containsExactly(new FieldViolation(Paging.SORT, ErrorCodes.FIELD_NOT_SORTABLE, "name")));

            request.setAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE,
                    new HandlerMethod(new Endpoints(), Endpoints.class.getMethod("undeclared", PageQuery.class)));
            assertThatThrownBy(() -> Paging.toPageable(new PageQuery(null, null, null)))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
        assertThatThrownBy(() -> Paging.toPageable(new PageQuery(null, null, null)))
                .isInstanceOf(IllegalStateException.class);
    }

    /** Controller methods of the test above. */
    static class Endpoints {

        @SortableFields({"code", "id"})
        public void list(PageQuery query) {
            // fixture
        }

        public void undeclared(PageQuery query) {
            // fixture
        }
    }

    @Test
    void pageResponse_copiesPageAndMapsContent() {
        var page = new PageImpl<>(List.of(1, 2), PageRequest.of(1, 2), 7);

        assertThat(PageResponse.of(page, number -> new Ref((long) number, "n" + number)))
                .isEqualTo(new PageResponse<>(List.of(new Ref(1L, "n1"), new Ref(2L, "n2")), 1, 2, 7));
    }
}
