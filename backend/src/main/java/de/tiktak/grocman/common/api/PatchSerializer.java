package de.tiktak.grocman.common.api;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;

/**
 * Writes a {@link Patch} so that its three cases differ: absent as {@code []}, {@code null} as {@code [null]}, a value
 * as {@code [value]}. No answer contains one; a request is written only to be compared with its repetition (FM-BK-6),
 * and without this the values would be missing there.
 */
class PatchSerializer extends ValueSerializer<Patch<?>> {

    @Override
    public void serialize(Patch<?> patch, JsonGenerator generator, SerializationContext context) {
        generator.writeStartArray();
        patch.ifPresent(value -> {
            if (value == null) {
                generator.writeNull();
            } else {
                context.writeValue(generator, value);
            }
        });
        generator.writeEndArray();
    }
}
