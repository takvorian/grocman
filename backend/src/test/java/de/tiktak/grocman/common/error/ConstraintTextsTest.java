package de.tiktak.grocman.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.common.text.PropertiesMessageResolver;
import jakarta.validation.Constraint;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedArrayType;
import java.lang.reflect.AnnotatedParameterizedType;
import java.lang.reflect.AnnotatedType;
import java.lang.reflect.AnnotatedWildcardType;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Parameter;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * L9/N6c (API-C-5): every bean-validation constraint declared or used in the main code (on classes, fields, record
 * components, methods, parameters and type arguments such as {@code List<@NotBlank String>}) has a field text
 * {@code server.validation.<CODE>} in English and German.
 */
class ConstraintTextsTest {

    private final MessageResolver messages = new PropertiesMessageResolver();

    @Test
    void everyConstraintInMainCode_hasTextsInEnglishAndGerman() {
        Set<String> codes = new TreeSet<>();
        new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("de.tiktak.grocman").stream()
                .map(JavaClass::reflect)
                .forEach(type -> codes.addAll(constraintCodes(type)));

        assertThat(codes).as("composed decimal constraints are found").contains("AMOUNT", "FACTOR", "PRICE");
        for (String code : codes) {
            String key = "server.validation." + code;
            for (Locale locale : new Locale[] {Locale.ENGLISH, Locale.GERMAN}) {
                assertThat(messages.resolve(key, locale)).as("%s in %s", key, locale).isNotEqualTo(key);
            }
        }
    }

    @Test // N6c: the scan sees record components, parameters and type arguments
    void scan_findsConstraintsInEveryPosition() {
        assertThat(constraintCodes(Fixture.class)).containsExactlyInAnyOrder("EMAIL", "NOT_BLANK", "SIZE");
    }

    record Fixture(@Email String mail, List<@NotBlank String> tags) {
        void rename(Map<String, @Size(max = 3) String> names) {
            // fixture
        }
    }

    static Set<String> constraintCodes(Class<?> type) {
        Stream<Annotation> annotations = Stream.of(
                Arrays.stream(type.getAnnotations()),
                Arrays.stream(type.getDeclaredFields()).flatMap(ConstraintTextsTest::annotationsOf),
                Stream.concat(Arrays.stream(type.getDeclaredMethods()), Arrays.stream(type.getDeclaredConstructors()))
                        .flatMap(ConstraintTextsTest::annotationsOf),
                type.isRecord() ? Arrays.stream(type.getRecordComponents()).flatMap(ConstraintTextsTest::annotationsOf)
                        : Stream.<Annotation>empty())
                .flatMap(stream -> stream);
        Set<String> codes = new TreeSet<>();
        annotations.map(Annotation::annotationType)
                .filter(annotationType -> annotationType.isAnnotationPresent(Constraint.class))
                .forEach(annotationType -> codes.add(ErrorCodes.constraintCode(annotationType.getSimpleName())));
        if (type.isAnnotation() && type.isAnnotationPresent(Constraint.class)) {
            codes.add(ErrorCodes.constraintCode(type.getSimpleName()));
        }
        return codes;
    }

    private static Stream<Annotation> annotationsOf(Field field) {
        return Stream.concat(Arrays.stream(field.getAnnotations()), typeAnnotations(field.getAnnotatedType()));
    }

    private static Stream<Annotation> annotationsOf(RecordComponent component) {
        return Stream.concat(Arrays.stream(component.getAnnotations()), typeAnnotations(component.getAnnotatedType()));
    }

    private static Stream<Annotation> annotationsOf(Executable executable) {
        Stream<Annotation> parameters = Arrays.stream(executable.getParameters())
                .flatMap(ConstraintTextsTest::annotationsOf);
        return Stream.of(Arrays.stream(executable.getAnnotations()),
                typeAnnotations(executable.getAnnotatedReturnType()), parameters).flatMap(stream -> stream);
    }

    private static Stream<Annotation> annotationsOf(Parameter parameter) {
        return Stream.concat(Arrays.stream(parameter.getAnnotations()), typeAnnotations(parameter.getAnnotatedType()));
    }

    /** Annotations on a type and, recursively, on its type arguments, array components and wildcard bounds. */
    private static Stream<Annotation> typeAnnotations(AnnotatedType type) {
        Stream<AnnotatedType> nested = switch (type) {
            case AnnotatedParameterizedType parameterized -> Arrays.stream(parameterized.getAnnotatedActualTypeArguments());
            case AnnotatedArrayType array -> Stream.of(array.getAnnotatedGenericComponentType());
            case AnnotatedWildcardType wildcard -> Stream.concat(Arrays.stream(wildcard.getAnnotatedUpperBounds()),
                    Arrays.stream(wildcard.getAnnotatedLowerBounds()));
            default -> Stream.empty();
        };
        return Stream.concat(Arrays.stream(type.getAnnotations()), nested.flatMap(ConstraintTextsTest::typeAnnotations));
    }
}
