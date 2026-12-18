package de.tiktak.grocman.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.common.text.PropertiesMessageResolver;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** API-C-5: every error and field code has an English and a German text. */
class ErrorCodesTest {

    private final MessageResolver messages = new PropertiesMessageResolver();

    @Test
    void everyCode_hasTextsInEnglishAndGerman() throws IllegalAccessException {
        for (Field constant : constants()) {
            String code = (String) constant.get(null);
            String key = (constant.getName().startsWith("FIELD_") ? "server.validation." : "server.error.") + code;
            for (Locale locale : List.of(Locale.ENGLISH, Locale.GERMAN)) {
                assertThat(messages.resolve(key, locale)).as("%s in %s", key, locale).isNotEqualTo(key);
            }
            assertThat(messages.resolve(key, Locale.GERMAN)).as("German text of %s", key)
                    .isNotEqualTo(messages.resolve(key, Locale.ENGLISH));
        }
    }

    private static List<Field> constants() {
        return Arrays.stream(ErrorCodes.class.getDeclaredFields())
                .filter(field -> Modifier.isStatic(field.getModifiers()) && field.getType() == String.class)
                .toList();
    }
}
