package de.tiktak.grocman.common.api;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.parameters.Parameter;
import java.util.List;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;

/**
 * API-C-4, API-C-12: every list operation documents the properties its {@code sort} parameter accepts, read from the
 * {@link SortableFields} of the controller method, the same annotation {@link Paging#toPageable(PageQuery)} checks
 * against: as extension {@value #EXTENSION} (on the operation and on the {@code sort} parameter) and in the
 * description of the {@code sort} parameter.
 */
@Component
public class SortableFieldsOpenApiCustomizer implements OperationCustomizer {

    static final String EXTENSION = "x-sortable-fields";
    private static final String SORTABLE_BY = " Sortable by: ";
    private static final String SEPARATOR = ", ";
    private static final String END = ".";

    @Override
    public Operation customize(Operation operation, HandlerMethod handlerMethod) {
        SortableFields declared = handlerMethod.getMethodAnnotation(SortableFields.class);
        if (declared == null) {
            return operation;
        }
        List<String> fields = List.of(declared.value());
        operation.addExtension(EXTENSION, fields);
        if (operation.getParameters() != null) {
            operation.setParameters(operation.getParameters().stream()
                    .map(parameter -> Paging.SORT.equals(parameter.getName()) ? documented(parameter, fields)
                            : parameter)
                    .toList());
        }
        return operation;
    }

    /** A copy of the {@code sort} parameter (springdoc may share it between operations) that names the fields. */
    private static Parameter documented(Parameter sort, List<String> fields) {
        Parameter copy = new Parameter().name(sort.getName()).in(sort.getIn()).required(sort.getRequired())
                .description(sort.getDescription() + SORTABLE_BY + String.join(SEPARATOR, fields) + END)
                .schema(sort.getSchema());
        if (sort.getExample() != null) {
            copy.example(sort.getExample());
        }
        if (sort.getExtensions() != null) {
            sort.getExtensions().forEach(copy::addExtension);
        }
        copy.addExtension(EXTENSION, fields);
        return copy;
    }
}
