package de.tiktak.grocman.common.api;

import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.BeanProperty;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.util.AccessPattern;

/**
 * Reads a {@link Patch}: an absent property becomes {@link Patch#absent()}, JSON {@code null} {@link Patch#ofNull()},
 * any other value is read by the deserializer of the value type (so the strict JSON rules of API-C-1 apply to it) and
 * wrapped with {@link Patch#ofNullable}.
 */
class PatchDeserializer extends ValueDeserializer<Patch<?>> {

    private final @Nullable ValueDeserializer<?> valueDeserializer;

    /** Uncontextualised instance named by {@code @JsonDeserialize}; Jackson replaces it per property. */
    PatchDeserializer() {
        this(null);
    }

    private PatchDeserializer(@Nullable ValueDeserializer<?> valueDeserializer) {
        this.valueDeserializer = valueDeserializer;
    }

    @Override
    public ValueDeserializer<?> createContextual(DeserializationContext context, @Nullable BeanProperty property) {
        JavaType patchType = property != null ? property.getType() : context.getContextualType();
        JavaType valueType = patchType.containedTypeOrUnknown(0);
        return new PatchDeserializer(context.findContextualValueDeserializer(valueType, property));
    }

    @Override
    public Patch<?> deserialize(JsonParser parser, DeserializationContext context) {
        if (valueDeserializer == null) {
            throw new IllegalStateException("Patch deserializer used without context");
        }
        return Patch.ofNullable(valueDeserializer.deserialize(parser, context));
    }

    /** JSON {@code null}: clear the value. */
    @Override
    public Patch<?> getNullValue(DeserializationContext context) {
        return Patch.ofNull();
    }

    /** Property missing from the JSON object: leave the value unchanged. */
    @Override
    public Object getAbsentValue(DeserializationContext context) {
        return Patch.absent();
    }

    @Override
    public AccessPattern getNullAccessPattern() {
        return AccessPattern.CONSTANT;
    }
}
