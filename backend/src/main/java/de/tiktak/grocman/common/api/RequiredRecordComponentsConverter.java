package de.tiktak.grocman.common.api;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.lang.reflect.AnnotatedParameterizedType;
import java.lang.reflect.RecordComponent;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JavaType;

/**
 * OpenAPI conventions for DTO records (API-C-12); the generated TypeScript and Kotlin clients rely on them.
 * <ul>
 *   <li>Every record component is {@code required} unless it is annotated with JSpecify's {@link Nullable}.</li>
 *   <li>A {@link Patch} component (partial update, API-C-3) is shown as its value type and is never required: absent
 *       means unchanged. It is nullable ({@code null} clears the value) unless the value type or the component is
 *       {@link NotNull}. The constraints on the value type ({@code Patch<@Size(max = 254) String>}) appear like those of a
 *       plain component.</li>
 *   <li>A property of a {@code *Response} record never has the type {@code null}: an optional property is absent, not
 *       {@code null} (the API mapper omits {@code null}); it is simply not required.</li>
 * </ul>
 */
@Component
public class RequiredRecordComponentsConverter implements ModelConverter {

    private static final String REF_PREFIX = "#/components/schemas/";
    private static final String NULL_TYPE = "null";
    private static final String RESPONSE_SUFFIX = "Response";

    private final ConstraintSchemas constraints = new ConstraintSchemas();

    @Override
    public Schema<?> resolve(AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
        if (!chain.hasNext()) {
            return null;
        }
        JavaType javaType = Json.mapper().constructType(type.getType());
        if (javaType.getRawClass() == Patch.class) {
            return context.resolve(valueTypeOf(type, javaType));
        }
        Schema<?> schema = chain.next().resolve(type, context, chain);
        Class<?> rawClass = javaType.getRawClass();
        Schema<?> model = schema != null && schema.get$ref() != null && schema.get$ref().startsWith(REF_PREFIX)
                ? context.getDefinedModels().get(schema.get$ref().substring(REF_PREFIX.length()))
                : schema;
        if (rawClass.isRecord() && model != null && model.getProperties() != null) {
            markRequired(rawClass, model);
        }
        return schema;
    }

    /** The value type of a {@link Patch} in the place of the patch, with the same context (property, annotations). */
    private static AnnotatedType valueTypeOf(AnnotatedType patch, JavaType patchType) {
        return new AnnotatedType(patchType.containedTypeOrUnknown(0))
                .ctxAnnotations(patch.getCtxAnnotations())
                .parent(patch.getParent())
                .propertyName(patch.getPropertyName())
                .schemaProperty(patch.isSchemaProperty())
                .resolveAsRef(patch.isResolveAsRef())
                .jsonViewAnnotation(patch.getJsonViewAnnotation());
    }

    private void markRequired(Class<?> record, Schema<?> model) {
        for (RecordComponent component : record.getRecordComponents()) {
            Schema<?> property = model.getProperties().get(component.getName());
            if (property == null) {
                continue;
            }
            if (component.getType() == Patch.class) {
                notRequired(model, component.getName());
                applyValueConstraints(component, property, model);
                if (!isNotNullPatch(component)) {
                    model.getProperties().put(component.getName(), nullable(property));
                }
                continue;
            }
            if (isResponse(record)) {
                withoutNullType(property);
            }
            boolean nullable = component.isAnnotationPresent(Nullable.class)
                    || component.getAnnotatedType().isAnnotationPresent(Nullable.class);
            if (!nullable && (model.getRequired() == null || !model.getRequired().contains(component.getName()))) {
                model.addRequiredItem(component.getName());
            }
        }
    }

    /**
     * swagger-core sees only the annotations of the component, not those on the value type of the patch
     * ({@code Patch<@Size(max = 254) String>}): hand them over as for a plain component. A reference is left alone,
     * as for a plain component.
     */
    private void applyValueConstraints(RecordComponent component, Schema<?> property, Schema<?> model) {
        if (property.get$ref() == null
                && component.getAnnotatedType() instanceof AnnotatedParameterizedType parameterized) {
            java.lang.reflect.AnnotatedType valueType = parameterized.getAnnotatedActualTypeArguments()[0];
            constraints.apply(property, valueType.getAnnotations(), model);
            if (property.getItems() != null) {
                applyItemConstraints(valueType, property.getItems(), model);
            }
        }
    }

    /**
     * swagger-core takes the value type of the patch for that of the items and gives them the limits of the list
     * ({@code Patch<@Size(max = 100) List<Long>>}): replace them with those of the items.
     */
    private void applyItemConstraints(java.lang.reflect.AnnotatedType listType, Schema<?> items, Schema<?> model) {
        items.minimum(null).maximum(null).minLength(null).maxLength(null);
        if (listType instanceof AnnotatedParameterizedType list) {
            constraints.apply(items, list.getAnnotatedActualTypeArguments()[0].getAnnotations(), model);
        }
    }

    /** Bean-validation annotations make springdoc mark a property required; absent is valid for a patch. */
    private static void notRequired(Schema<?> model, String property) {
        if (model.getRequired() != null) {
            model.getRequired().remove(property);
            if (model.getRequired().isEmpty()) {
                model.setRequired(null);
            }
        }
    }

    private static boolean isNotNullPatch(RecordComponent component) {
        boolean onComponent = component.isAnnotationPresent(NotNull.class)
                || component.getAnnotatedType().isAnnotationPresent(NotNull.class);
        boolean onValueType = component.getAnnotatedType() instanceof AnnotatedParameterizedType parameterized
                && parameterized.getAnnotatedActualTypeArguments()[0].isAnnotationPresent(NotNull.class);
        return onComponent || onValueType;
    }

    /** A response record (API-C): its optional properties are absent, never {@code null}. */
    private static boolean isResponse(Class<?> record) {
        return record.getSimpleName().endsWith(RESPONSE_SUFFIX);
    }

    /** A response property never has the type {@code null}, even when an annotation lists it among its types. */
    private static void withoutNullType(Schema<?> property) {
        if (property.getTypes() != null && property.getTypes().contains(NULL_TYPE)) {
            Set<String> types = new LinkedHashSet<>(property.getTypes());
            types.remove(NULL_TYPE);
            property.setTypes(types);
        }
    }

    /** OpenAPI 3.1: a typed schema gets the additional type {@code null}; a reference becomes "reference or null". */
    private static Schema<?> nullable(Schema<?> property) {
        if (property.get$ref() != null) {
            Schema<Object> nullValue = new Schema<>();
            nullValue.addType(NULL_TYPE);
            Schema<Object> referenceOrNull = new Schema<>();
            referenceOrNull.addAnyOfItem(property);
            referenceOrNull.addAnyOfItem(nullValue);
            return referenceOrNull;
        }
        if (property.getTypes() == null && property.getType() != null) {
            property.addType(property.getType());
        }
        property.addType(NULL_TYPE);
        return property;
    }
}
