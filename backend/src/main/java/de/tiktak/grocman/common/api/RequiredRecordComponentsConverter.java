package de.tiktak.grocman.common.api;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.media.Schema;
import java.lang.reflect.RecordComponent;
import java.util.Iterator;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * OpenAPI convention for DTO records (API-C-12): every record component is {@code required} unless it is annotated
 * with JSpecify's {@link Nullable}. The generated TypeScript and Kotlin clients rely on it.
 */
@Component
public class RequiredRecordComponentsConverter implements ModelConverter {

    private static final String REF_PREFIX = "#/components/schemas/";

    @Override
    public Schema<?> resolve(AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
        if (!chain.hasNext()) {
            return null;
        }
        Schema<?> schema = chain.next().resolve(type, context, chain);
        Class<?> rawClass = Json.mapper().constructType(type.getType()).getRawClass();
        Schema<?> model = schema != null && schema.get$ref() != null && schema.get$ref().startsWith(REF_PREFIX)
                ? context.getDefinedModels().get(schema.get$ref().substring(REF_PREFIX.length()))
                : schema;
        if (rawClass.isRecord() && model != null && model.getProperties() != null) {
            markRequired(rawClass, model);
        }
        return schema;
    }

    private static void markRequired(Class<?> record, Schema<?> model) {
        for (RecordComponent component : record.getRecordComponents()) {
            boolean nullable = component.isAnnotationPresent(Nullable.class)
                    || component.getAnnotatedType().isAnnotationPresent(Nullable.class);
            boolean known = model.getProperties().containsKey(component.getName());
            if (known && !nullable && (model.getRequired() == null || !model.getRequired().contains(component.getName()))) {
                model.addRequiredItem(component.getName());
            }
        }
    }
}
