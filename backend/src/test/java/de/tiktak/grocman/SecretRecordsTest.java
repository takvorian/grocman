package de.tiktak.grocman;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import jakarta.persistence.Entity;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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
 * {@code *password*}, {@code *secret*}, {@code *token*}, ignoring case) never print it: their {@code toString} ends
 * up in logs and exception messages (Q-NF-4). Entities never print a text field named like a secret or a
 * {@code *hash*}. Applies to every record and entity in main code, also those of later packages.
 */
class SecretRecordsTest {

    private static final Pattern SECRET = Pattern.compile("(?i).*(password|secret|token).*");
    private static final Pattern SECRET_FIELD = Pattern.compile("(?i).*(password|secret|token|hash).*");
    private static final Set<Class<?>> TEXT_TYPES = Set.of(String.class, char[].class, byte[].class);
    private static final String MARKER = "S3cret-Marker-";

    private static Stream<Class<?>> mainClasses() {
        return new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("de.tiktak.grocman").stream()
                .map(JavaClass::reflect);
    }

    static Stream<Class<?>> secretEntities() {
        return mainClasses().filter(type -> type.isAnnotationPresent(Entity.class))
                .filter(type -> !secretFields(type).isEmpty());
    }

    private static List<Field> secretFields(Class<?> type) {
        List<Field> fields = new ArrayList<>();
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            Arrays.stream(current.getDeclaredFields())
                    .filter(field -> !Modifier.isStatic(field.getModifiers()))
                    .filter(field -> TEXT_TYPES.contains(field.getType()))
                    .filter(field -> SECRET_FIELD.matcher(field.getName()).matches())
                    .forEach(fields::add);
        }
        return fields;
    }

    static Stream<Class<?>> secretRecords() {
        return mainClasses()
                .filter(Class::isRecord)
                .filter(type -> Arrays.stream(type.getRecordComponents()).anyMatch(SecretRecordsTest::isSecret));
    }

    private static boolean isSecret(RecordComponent component) {
        Class<?> type = component.getType();
        return TEXT_TYPES.contains(type) && SECRET.matcher(component.getName()).matches();
    }

    @org.junit.jupiter.api.Test // guards the scan itself
    void scan_findsTheKnownSecretRecords() {
        assertThat(secretRecords().map(Class::getSimpleName)).contains("LoginRequest", "PasswordChangeRequest",
                "NewUserAccount", "TokenSignInRequest", "TokenSignInResponse", "IssuedTokenResponse",
                "IssuedAccessToken");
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

    @org.junit.jupiter.api.Test // guards the scan itself
    void scan_findsTheKnownSecretEntities() {
        assertThat(secretEntities().map(Class::getSimpleName)).contains("UserAccount", "AccessToken");
    }

    @ParameterizedTest
    @MethodSource("secretEntities")
    void entityToString_hidesSecretFields(Class<?> type) throws Exception {
        Constructor<?> constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object entity = constructor.newInstance();
        List<Field> fields = secretFields(type);
        for (int index = 0; index < fields.size(); index++) {
            Field field = fields.get(index);
            field.setAccessible(true);
            field.set(entity, sample(field.getType(), index));
        }

        String printed = entity.toString();

        for (int index = 0; index < fields.size(); index++) {
            assertThat(printed).as(type.getSimpleName() + "." + fields.get(index).getName())
                    .doesNotContain(MARKER + index);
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
        if (type == char[].class) {
            return (MARKER + index).toCharArray();
        }
        if (type == byte[].class) {
            return (MARKER + index).getBytes(StandardCharsets.UTF_8);
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == long.class) {
            return 0L; // separate: in one conditional expression 0L would be promoted to a double
        }
        if (type == double.class) {
            return 0.0;
        }
        if (type.isPrimitive()) {
            return 0;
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
