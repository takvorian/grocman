package de.tiktak.grocman.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import de.tiktak.grocman.common.text.MessageResolver;
import de.tiktak.grocman.common.text.PropertiesMessageResolver;
import jakarta.validation.Constraint;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * L9 / API-C-5: every bean-validation constraint used or declared in the main code has a field text
 * {@code server.validation.<CODE>} in English and German.
 */
class ConstraintTextsTest {

    private static final JavaClasses MAIN = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("de.tiktak.grocman");

    private final MessageResolver messages = new PropertiesMessageResolver();

    @Test
    void everyConstraintInMainCode_hasTextsInEnglishAndGerman() {
        Set<String> codes = constraintCodes();
        assertThat(codes).as("composed decimal constraints are found").contains("AMOUNT", "FACTOR", "PRICE");
        for (String code : codes) {
            String key = "server.validation." + code;
            for (Locale locale : new Locale[] {Locale.ENGLISH, Locale.GERMAN}) {
                assertThat(messages.resolve(key, locale)).as("%s in %s", key, locale).isNotEqualTo(key);
            }
        }
    }

    private static Set<String> constraintCodes() {
        Set<String> codes = new TreeSet<>();
        for (JavaClass javaClass : MAIN) {
            if (javaClass.isAnnotation() && javaClass.isAnnotatedWith(Constraint.class)) {
                codes.add(ErrorCodes.constraintCode(javaClass.getSimpleName()));
            }
            annotationsOf(javaClass)
                    .map(JavaAnnotation::getRawType)
                    .filter(type -> type.isAnnotatedWith(Constraint.class))
                    .forEach(type -> codes.add(ErrorCodes.constraintCode(type.getSimpleName())));
        }
        return codes;
    }

    private static Stream<JavaAnnotation<?>> annotationsOf(JavaClass javaClass) {
        return Stream.of(
                javaClass.getAnnotations().stream(),
                javaClass.getFields().stream().flatMap(field -> field.getAnnotations().stream()),
                javaClass.getCodeUnits().stream().flatMap(unit -> unit.getAnnotations().stream()),
                javaClass.getCodeUnits().stream().flatMap(unit -> unit.getParameterAnnotations().stream()
                        .flatMap(Set::stream)))
                .flatMap(stream -> stream.map(annotation -> (JavaAnnotation<?>) annotation));
    }
}
