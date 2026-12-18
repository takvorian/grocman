package de.tiktak.grocman.common.api;

import jakarta.validation.valueextraction.ExtractedValue;
import jakarta.validation.valueextraction.UnwrapByDefault;
import jakarta.validation.valueextraction.ValueExtractor;

/**
 * Lets bean validation check the value of a {@link Patch} ({@code Patch<@Size(max = 100) String>}): a value and an
 * explicit {@code null} are validated (so {@code @NotNull} rejects {@code null}), an absent property is not. Registered
 * through {@code META-INF/services/jakarta.validation.valueextraction.ValueExtractor}. Violations are reported on the
 * property itself ({@code displayName}), as for a plain value. Unwrapped by default, like {@code Optional}: a constraint
 * written on the component ({@code @Size(max = 100) Patch<String>}) also applies to the value; the convention is to
 * write it on the value type.
 */
@UnwrapByDefault
public class PatchValueExtractor implements ValueExtractor<Patch<@ExtractedValue ?>> {

    @Override
    public void extractValues(Patch<?> originalValue, ValueReceiver receiver) {
        if (originalValue.isPresent()) {
            receiver.value(null, originalValue.value());
        }
    }
}
