package de.tiktak.grocman.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.method.HandlerMethod;

/** M1-B0 (3), API-C-4: every list operation documents its sort properties from @SortableFields. */
class SortableFieldsOpenApiCustomizerTest {

    private final SortableFieldsOpenApiCustomizer customizer = new SortableFieldsOpenApiCustomizer();

    @Test
    void listOperation_namesItsSortableFields_onACopyOfTheSortParameter() throws NoSuchMethodException {
        Parameter page = new Parameter().name("page").in("query");
        Parameter sort = new Parameter().name("sort").in("query").description("Sort order.")
                .schema(new StringSchema());
        Operation operation = new Operation().parameters(List.of(page, sort));

        customizer.customize(operation, handler("list"));

        assertThat(operation.getExtensions()).containsEntry(SortableFieldsOpenApiCustomizer.EXTENSION,
                List.of("username", "id"));
        assertThat(operation.getParameters().get(0)).isSameAs(page);
        Parameter documented = operation.getParameters().get(1);
        assertThat(documented.getDescription()).isEqualTo("Sort order. Sortable by: username, id.");
        assertThat(documented.getExtensions()).containsEntry(SortableFieldsOpenApiCustomizer.EXTENSION,
                List.of("username", "id"));
        assertThat(documented.getExample()).isEqualTo("username,asc");
        assertThat(documented.getSchema()).isSameAs(sort.getSchema());
        assertThat(sort.getDescription()).as("the shared original stays as it was").isEqualTo("Sort order.");
    }

    @Test
    void otherOperations_stayAsTheyAre() throws NoSuchMethodException {
        Operation operation = new Operation();

        customizer.customize(operation, handler("plain"));

        assertThat(operation.getExtensions()).isNull();
    }

    private static HandlerMethod handler(String name) throws NoSuchMethodException {
        return new HandlerMethod(new Endpoints(), name.equals("list")
                ? Endpoints.class.getMethod(name, PageQuery.class) : Endpoints.class.getMethod(name));
    }

    /** Controller methods of the tests. */
    static class Endpoints {

        @SortableFields({"username", "id"})
        public void list(PageQuery query) {
            // fixture
        }

        public void plain() {
            // fixture
        }
    }
}
