package de.tiktak.grocman;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Records holding a secret (a text component, {@code String}, {@code char[]} or {@code byte[]}, named like
 * {@code *password*}, {@code *secret*}, {@code *token*}, ignoring case) never print it: their {@code toString} ends up in logs and exception messages (Q-NF-4). Applies to every record in main code,
 * also those of later packages.
 */
class SecretRecordsTest {

    private static final Pattern SECRET = Pattern.compile("(?i).*(password|secret|token).*");
    private static final String MARKER = "S3cret-Marker-";

    static Stream<Class<?>> secretRecords() {
        return new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("de.tiktak.grocman").stream()
                .map(JavaClass::reflect)
                .filter(Class::isRecord)
                .filter(type -> Arrays.stream(type.getRecordComponents()).anyMatch(SecretRecordsTest::isSecret));
    }

    private static boolean isSecret(RecordComponent component) {
        Class<?> type = component.getType();
        return (type == String.class || type == char[].class || type == byte[].class)
                && SECRET.matcher(component.getName()).matches();
    }

    @org.junit.jupiter.api.Test // guards the scan itself
    void scan_findsTheKnownSecretRecords() {
        assertThat(secretRecords().map(Class::getSimpleName)).contains("LoginRequest", "PasswordChangeRequest",
                "NewUserAccount");
    }

    @ParameterizedTest
    @MethodSource("secretRecords")
    void toString_hidesTheSecret(Class<?> type) throws Exception {
        RecordComponent[] components = type.getRecordComponents();
        Object[] values = new Object[components.length];
        for (int index = 0; index < components.length; index++) {
            values[index] = sample(components[index].getType(), index);
        }
        Constructor<?> constructor = type.getDeclaredConstructor(
                Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new));
        constructor.setAccessible(true);

        String printed = constructor.newInstance(values).toString();

        for (int index = 0; index < components.length; index++) {
            if (isSecret(components[index])) {
                assertThat(printed).as(type.getSimpleName() + "." + components[index].getName())
                        .doesNotContain(MARKER + index);
            }
        }
    }

    @ParameterizedTest
    @MethodSource("secretRecords")
    void secretRecords_declareTheirOwnToString(Class<?> type) {
        assertThat(type.getDeclaredMethods()).as("declares toString").anyMatch(method -> method.getName()
                .equals("toString") && method.getParameterCount() == 0);
    }

    private static Object sample(Class<?> type, int index) {
        if (type == String.class) {
            return MARKER + index;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type.isPrimitive()) {
            return type == long.class ? 0L : type == double.class ? 0.0 : 0;
        }
        if (type == Set.class) {
            return Set.of();
        }
        if (type == List.class) {
            return List.of();
        }
        if (type == Map.class) {
            return Map.of();
        }
        return null;
    }
}
