package de.tiktak.grocman.settings.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Converts the values of one setting type (FM-SET): typed value ↔ canonical string (the stored form) ↔ API value
 * ({@code String}, {@code Long}, {@code BigDecimal}, {@code Boolean} or {@code List<String>}, the Java form of the JSON
 * value). Obtain instances from {@link SettingCodecs}.
 *
 * @param <T> the typed value other modules read
 */
public abstract class SettingCodec<T> {

    private final SettingType type;

    SettingCodec(SettingType type) {
        this.type = type;
    }

    public SettingType type() {
        return type;
    }

    /** Values a client may choose from; empty when the type has no fixed list. */
    public List<String> allowedValues() {
        return List.of();
    }

    /** Enum name for the labels {@code common.enum.<enumName>.<VALUE>}; {@code null} unless an enum type. */
    public @Nullable String enumName() {
        return null;
    }

    /** The typed value of a canonical string; {@link InvalidSettingValueException} when it does not fit (any more). */
    abstract T parse(String canonical);

    /** The canonical string of a typed value. */
    abstract String format(T value);

    /**
     * Checks an API value and returns its canonical string.
     *
     * @throws InvalidSettingValueException with {@code INVALID} for a value of the wrong JSON type, or the specific
     *     code of the rule it breaks
     */
    abstract String canonicalize(Object apiValue);

    /** The API value of a canonical string. */
    Object toApi(String canonical) {
        return canonical;
    }

    static InvalidSettingValueException wrongType() {
        return new InvalidSettingValueException(ErrorCodes.FIELD_INVALID);
    }

    static String requireText(Object apiValue) {
        if (apiValue instanceof String text) {
            return text;
        }
        throw wrongType();
    }
}
