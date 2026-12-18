package de.tiktak.grocman;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.GeneralCodingRules;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.transaction.annotation.Transactional;

/**
 * Architecture rules of the modular monolith (Pflichtenheft 2.3/3.2, CLAUDE.md "Backend conventions").
 * A new module only adds its name to {@link #MODULES}.
 */
class ArchitectureTest {

    /** Business modules; {@code common} is not listed: every module may use it, it uses none. */
    static final List<String> MODULES = List.of("settings");

    private static final String ROOT = "de.tiktak.grocman";
    private static final String COMMON = ROOT + ".common..";
    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(ROOT);

    static Stream<String> allModules() {
        return Stream.concat(Stream.of("common"), MODULES.stream());
    }

    static Stream<String> modules() {
        return MODULES.stream();
    }

    @Test
    void everyTopLevelPackage_isARegisteredModule() {
        Set<String> packages = CLASSES.stream()
                .map(JavaClass::getPackageName)
                .filter(name -> name.startsWith(ROOT + "."))
                .map(name -> name.substring(ROOT.length() + 1).split("\\.")[0])
                .collect(Collectors.toCollection(TreeSet::new));

        assertThat(allModules().toList()).as("register new modules in ArchitectureTest.MODULES")
                .containsAll(packages);
    }

    /** Rule 1: inside a module api → domain → persistence. */
    @ParameterizedTest
    @MethodSource("allModules")
    void layers_dependOnlyDownwards(String module) {
        String base = ROOT + "." + module;
        noClasses().that().resideInAnyPackage(base + ".domain..", base + ".persistence..")
                .should().dependOnClassesThat().resideInAPackage(base + ".api..")
                .allowEmptyShould(true).check(CLASSES);
        noClasses().that().resideInAPackage(base + ".api..")
                .should().dependOnClassesThat().resideInAPackage(base + ".persistence..")
                .allowEmptyShould(true).check(CLASSES);
    }

    /** Rule 2: other modules use a module only through its domain services, never its persistence or api. */
    @ParameterizedTest
    @MethodSource("modules")
    void modules_doNotTouchForeignPersistenceOrApi(String module) {
        String base = ROOT + "." + module;
        noClasses().that().resideOutsideOfPackage(base + "..")
                .should().dependOnClassesThat().resideInAnyPackage(base + ".persistence..", base + ".api..")
                .check(CLASSES);
    }

    /** Rule 2: common is used by all modules and uses none. */
    @Test
    void common_usesNoOtherModule() {
        String[] modulePackages = MODULES.stream().map(module -> ROOT + "." + module + "..").toArray(String[]::new);
        noClasses().that().resideInAPackage(COMMON)
                .should().dependOnClassesThat().resideInAnyPackage(modulePackages)
                .check(CLASSES);
    }

    /** Rule 3: the current time only comes from the injected Clock. */
    @Test
    void time_isReadOnlyFromTheClockBean() {
        NO_NOW_WITHOUT_CLOCK.check(CLASSES);
        noClasses().that().resideOutsideOfPackage(ROOT + ".common.config..")
                .should().callMethodWhere(target("system clock", call -> call.getTarget().getOwner()
                        .isEquivalentTo(Clock.class) && call.getName().startsWith("system")))
                .check(CLASSES);
    }

    /** Rule 4: logging only through SLF4J. */
    @Test
    void noStandardStreamsOrPrintStackTrace() {
        GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS.check(CLASSES);
    }

    /** Rule 5: constructor injection only. */
    @Test
    void noFieldInjection() {
        GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION.check(CLASSES);
    }

    /** Q-NF-3: transactions are opened in domain services, never in controllers or with the JTA annotation. */
    @Test
    void transactions_belongToTheDomainLayer() {
        noClasses().that().resideInAPackage("..api..")
                .should().beAnnotatedWith(Transactional.class)
                .orShould().dependOnClassesThat().haveFullyQualifiedName("jakarta.transaction.Transactional")
                .check(CLASSES);
    }

    @Test
    void clockRule_detectsViolations() {
        JavaClasses violating = new ClassFileImporter().importClasses(UsesSystemTime.class);

        assertThat(NO_NOW_WITHOUT_CLOCK.evaluate(violating).hasViolation()).isTrue();
    }

    private static final ArchRule NO_NOW_WITHOUT_CLOCK = noClasses()
            .should().callMethodWhere(target("java.time now() without Clock", ArchitectureTest::isNowWithoutClock));

    private static boolean isNowWithoutClock(JavaMethodCall call) {
        List<?> parameters = call.getTarget().getRawParameterTypes();
        boolean withClock = parameters.size() == 1
                && call.getTarget().getRawParameterTypes().getFirst().isEquivalentTo(Clock.class);
        return call.getTarget().getOwner().getPackageName().equals("java.time")
                && call.getName().equals("now") && !withClock;
    }

    private static DescribedPredicate<JavaMethodCall> target(String description,
            java.util.function.Predicate<JavaMethodCall> predicate) {
        return DescribedPredicate.describe(description, predicate);
    }

    /** Fixture for {@link #clockRule_detectsViolations()}. */
    static final class UsesSystemTime {
        java.time.LocalDate today() {
            return java.time.LocalDate.now();
        }
    }
}
