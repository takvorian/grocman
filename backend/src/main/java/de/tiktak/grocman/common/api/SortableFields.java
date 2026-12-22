package de.tiktak.grocman.common.api;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The properties a list endpoint may be sorted by (API-C-4), on the controller method that takes the
 * {@link PageQuery}. It is the only place they are named: {@link Paging#toPageable(PageQuery)} validates the
 * {@code sort} parameter against it, and the OpenAPI description lists them ({@link SortableFieldsOpenApiCustomizer}),
 * so the documentation cannot drift from the code. {@code ArchitectureTest} requires it on every method with a
 * {@code PageQuery} and nowhere else.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface SortableFields {

    /** The sort properties (names of the response properties, as the API documents them). */
    String[] value();
}
