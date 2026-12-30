package de.tiktak.grocman;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.constructors;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static org.assertj.core.api.Assertions.assertThat;

import archfixture.MisplacedConfig;
import archfixture.SystemTimeUser;
import archfixture.api.CustomErrorController;
import archfixture.api.EndpointAccess;
import archfixture.api.ListEndpoints;
import archfixture.api.InvalidRequests;
import archfixture.api.ResponseStatuses;
import archfixture.api.SessionOnlyEndpoints;
import archfixture.api.UserAdministrationEndpoints;
import archfixture.api.TransactionalController;
import archfixture.config.LogicConfig;
import archfixture.config.ConstructorLogicConfig;
import archfixture.config.PlainConfig;
import archfixture.config.StatefulConfig;
import archfixture.driver.H2DriverUser;
import archfixture.driver.MariaDbDriverUser;
import archfixture.driver.PostgresDriverUser;
import archfixture.nativesql.EntityManagerNativeQuery;
import archfixture.nativesql.FormulaEntity;
import archfixture.nativesql.HibernateNativeQuery;
import archfixture.nativesql.JdbcClientUser;
import archfixture.nativesql.JdbcTemplateUser;
import archfixture.nativesql.MetadataReaderElsewhere;
import archfixture.nativesql.NamedJdbcTemplateUser;
import archfixture.nativesql.NamedNativeQueryEntity;
import archfixture.nativesql.NativeQueryAnnotationRepository;
import archfixture.nativesql.NativeQueryRepository;
import archfixture.nativesql.RawStatementUser;
import archfixture.nativesql.SqlRestrictionEntity;
import archfixture.persistence.BulkUpdateRepository;
import archfixture.persistence.EntityManagerBulkUpdates;
import archfixture.persistence.FinalEntity;
import archfixture.persistence.FinalMethodEntities;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaConstructor;
import com.tngtech.archunit.core.domain.JavaConstructorCall;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.GeneralCodingRules;
import de.tiktak.grocman.common.api.PageQuery;
import de.tiktak.grocman.common.api.SortableFields;
import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.Factor;
import de.tiktak.grocman.common.validation.Price;
import de.tiktak.grocman.security.domain.AuthenticatedEndpoint;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.PublicEndpoint;
import de.tiktak.grocman.security.domain.RequiresPermission;
import jakarta.persistence.Entity;
import jakarta.persistence.MappedSuperclass;
import jakarta.validation.Valid;
import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedArrayType;
import java.lang.reflect.AnnotatedParameterizedType;
import java.lang.reflect.AnnotatedType;
import java.lang.reflect.AnnotatedWildcardType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.data.jpa.repository.Query;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Architecture rules of the modular monolith (Pflichtenheft 2.3/3.2, CLAUDE.md "Backend conventions").
 * A new module only adds its name to {@link #MODULES}. Rules that are easy to get wrong have a self-test against the
 * deliberate violations in the test package {@code archfixture}.
 */
class ArchitectureTest {

    /** Business modules; {@code common} is not listed: every module may use it, it uses none. */
    static final List<String> MODULES = List.of("security", "setting", "i18n", "key", "file",
            "delivery", "masterdata", "label",
            "barcode", "stock", "notification", "importing");

    private static final String ROOT = "de.tiktak.grocman";
    private static final String COMMON = "common";
    /** Sub-packages of a module (L7); other modules may only use {@code domain}. */
    private static final Set<String> MODULE_PACKAGES = Set.of("api", "domain", "persistence", "config");
    /** {@code common} additionally has its shared building blocks, all usable by every module. */
    private static final Set<String> COMMON_PACKAGES = Set.of("api", "domain", "persistence", "config", "error",
            "json", "text", "validation");
    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(ROOT);

    static Stream<String> allModules() {
        return Stream.concat(Stream.of(COMMON), MODULES.stream());
    }

    static Stream<String> modules() {
        return MODULES.stream();
    }

    // --- Module structure (L7) ----------------------------------------------------------------------------------

    @Test
    void rootPackage_containsOnlyTheApplicationClass() {
        classes().that().resideInAPackage(ROOT).should().haveSimpleName(GrocmanApplication.class.getSimpleName())
                .check(CLASSES);
    }

    @Test
    void everyClass_residesInARegisteredModuleAndAnAllowedSubPackage() {
        List<String> misplaced = CLASSES.stream()
                .map(JavaClass::getPackageName)
                .filter(name -> name.startsWith(ROOT + "."))
                .distinct()
                .filter(name -> !isAllowedPackage(name.substring(ROOT.length() + 1).split("\\.")))
                .toList();

        assertThat(misplaced).as("packages outside %s / module sub-packages %s (common: %s); register new modules "
                + "in ArchitectureTest.MODULES", MODULES, MODULE_PACKAGES, COMMON_PACKAGES).isEmpty();
    }

    private static boolean isAllowedPackage(String[] segments) {
        if (segments.length < 2) {
            return false;
        }
        if (segments[0].equals(COMMON)) {
            return COMMON_PACKAGES.contains(segments[1]);
        }
        return MODULES.contains(segments[0]) && MODULE_PACKAGES.contains(segments[1]);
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

    /** Rule 2: other modules use a module only through its domain (services, value types). */
    @ParameterizedTest
    @MethodSource("modules")
    void modules_useOtherModulesOnlyThroughTheirDomain(String module) {
        String base = ROOT + "." + module;
        noClasses().that().resideOutsideOfPackage(base + "..")
                .should().dependOnClassesThat(DescribedPredicate.describe("are in " + module + " outside its domain",
                        target -> target.getPackageName().startsWith(base + ".")
                                && !target.getPackageName().startsWith(base + ".domain")))
                .check(CLASSES);
    }

    /** Rule 2: common is used by all modules and uses none. */
    @Test
    void common_usesNoOtherModule() {
        String[] modulePackages = MODULES.stream().map(module -> ROOT + "." + module + "..").toArray(String[]::new);
        noClasses().that().resideInAPackage(ROOT + "." + COMMON + "..")
                .should().dependOnClassesThat().resideInAnyPackage(modulePackages)
                .check(CLASSES);
    }

    // --- Time (rule 3, L6) --------------------------------------------------------------------------------------

    private static final ArchRule NO_SYSTEM_TIME = noClasses()
            .should().callMethodWhere(DescribedPredicate.describe("reads the system time without the Clock bean",
                    ArchitectureTest::readsSystemTime))
            .orShould().callConstructorWhere(DescribedPredicate.describe("new Date() or new GregorianCalendar()",
                    ArchitectureTest::isCurrentDate));

    private static boolean readsSystemTime(JavaMethodCall call) {
        JavaClass owner = call.getTarget().getOwner();
        List<JavaClass> parameters = call.getTarget().getRawParameterTypes();
        boolean javaTimeNow = owner.getPackageName().equals("java.time") && call.getName().equals("now")
                && !(parameters.size() == 1 && parameters.getFirst().isEquivalentTo(Clock.class));
        boolean currentTimeMillis = owner.isEquivalentTo(System.class) && call.getName().equals("currentTimeMillis");
        boolean calendar = owner.isAssignableTo(Calendar.class) && call.getName().equals("getInstance");
        return javaTimeNow || currentTimeMillis || calendar;
    }

    private static boolean isCurrentDate(JavaConstructorCall call) {
        JavaClass owner = call.getTarget().getOwner();
        return (owner.isEquivalentTo(Date.class) || owner.isEquivalentTo(GregorianCalendar.class))
                && call.getTarget().getRawParameterTypes().isEmpty();
    }

    /** Rule 3: the current time only comes from the injected Clock. */
    @Test
    void time_isReadOnlyFromTheClockBean() {
        NO_SYSTEM_TIME.check(CLASSES);
        noClasses().that().resideOutsideOfPackage(ROOT + ".common.config..")
                .should().callMethodWhere(DescribedPredicate.describe("Clock.system*()", call -> call.getTarget()
                        .getOwner().isEquivalentTo(Clock.class) && call.getName().startsWith("system")))
                .check(CLASSES);
    }

    @Test
    void timeRule_detectsEveryWayToReadTheSystemTime() {
        assertThat(violations(NO_SYSTEM_TIME, SystemTimeUser.class)).isEqualTo(6);
    }

    // --- Success status (API-C-12) ------------------------------------------------------------------------------

    /** The success status of each ResponseEntity factory method; ok() and status(HttpStatus.X) are read as well. */
    private static final Map<String, HttpStatus> SUCCESS_FACTORIES = Map.of(
            "ok", HttpStatus.OK, "created", HttpStatus.CREATED, "accepted", HttpStatus.ACCEPTED,
            "noContent", HttpStatus.NO_CONTENT);

    /**
     * A method that builds a ResponseEntity with a success status builds the status it declares (@ResponseStatus on the
     * method or its class, else 200), which is the one the OpenAPI description documents. Read are the factory
     * methods of ResponseEntity and the HttpStatus constants the method reads; not seen are statuses given as numbers,
     * through HttpStatus.valueOf or HttpStatusCode, or passed in from elsewhere.
     */
    private static final ArchRule SUCCESS_STATUS_AS_DECLARED = methods()
            .should(new ArchCondition<JavaMethod>("build only the success status they declare") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    HttpStatus declared = declaredStatus(method);
                    builtSuccessStatuses(method).stream().filter(built -> built != declared).forEach(built ->
                            events.add(SimpleConditionEvent.violated(method, method.getFullName() + " builds "
                                    + built + " but declares " + declared)));
                }
            }).allowEmptyShould(true);

    private static HttpStatus declaredStatus(JavaMethod method) {
        ResponseStatus status = AnnotatedElementUtils.findMergedAnnotation(method.reflect(), ResponseStatus.class);
        if (status == null) {
            status = AnnotatedElementUtils.findMergedAnnotation(method.getOwner().reflect(), ResponseStatus.class);
        }
        return status == null ? HttpStatus.OK : status.code();
    }

    private static Set<HttpStatus> builtSuccessStatuses(JavaMethod method) {
        Set<HttpStatus> built = new HashSet<>();
        method.getMethodCallsFromSelf().stream()
                .filter(call -> call.getTargetOwner().isEquivalentTo(ResponseEntity.class))
                .map(call -> SUCCESS_FACTORIES.get(call.getName())).filter(Objects::nonNull).forEach(built::add);
        boolean buildsEntity = method.getMethodCallsFromSelf().stream()
                .anyMatch(call -> call.getTargetOwner().isEquivalentTo(ResponseEntity.class))
                || method.getConstructorCallsFromSelf().stream()
                        .anyMatch(call -> call.getTargetOwner().isEquivalentTo(ResponseEntity.class));
        if (buildsEntity) {
            method.getFieldAccesses().stream()
                    .filter(access -> access.getTargetOwner().isEquivalentTo(HttpStatus.class))
                    .map(access -> HttpStatus.valueOf(access.getName()))
                    .filter(HttpStatus::is2xxSuccessful).forEach(built::add);
        }
        return built;
    }

    @Test
    void responseEntities_buildTheDeclaredSuccessStatus() {
        SUCCESS_STATUS_AS_DECLARED.check(CLASSES);
    }

    @Test
    void successStatusRule_detectsEveryMismatch() {
        assertThat(violations(SUCCESS_STATUS_AS_DECLARED, ResponseStatuses.class)).isEqualTo(4);
    }

    // --- JDBC drivers --------------------------------------------------------------------------------------------

    private static final String BINARY_UPLOADS = ROOT + ".file.persistence.MariaDbBinaryUploads";

    private static final ArchRule DRIVERS_ONLY_WHERE_ALLOWED = CompositeArchRule
            .of(noClasses().that().doNotHaveFullyQualifiedName(BINARY_UPLOADS)
                    .should().dependOnClassesThat().resideInAPackage("org.mariadb.."))
            .and(noClasses().should().dependOnClassesThat().resideInAnyPackage("org.postgresql..", "org.h2.."));

    /** The drivers are runtime dependencies: only MariaDbBinaryUploads reads the URL with the MariaDB parser. */
    @Test
    void driverClasses_areUsedOnlyByTheMariaDbUrlCheck() {
        DRIVERS_ONLY_WHERE_ALLOWED.check(CLASSES);
    }

    @ParameterizedTest
    @ValueSource(classes = {MariaDbDriverUser.class, PostgresDriverUser.class, H2DriverUser.class})
    void driverRule_detectsEveryDriver(Class<?> fixture) {
        assertThat(violations(DRIVERS_ONLY_WHERE_ALLOWED, fixture)).as(fixture.getName()).isPositive();
    }

    // --- Coding rules (rules 4, 5) ------------------------------------------------------------------------------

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

    // --- Transactions (Q-NF-3, F3) ------------------------------------------------------------------------------

    private static final ArchRule NO_TRANSACTIONS_IN_API = noClasses().that().resideInAPackage("..api..")
            .should().beAnnotatedWith(Transactional.class)
            .orShould().beAnnotatedWith(jakarta.transaction.Transactional.class);

    private static final ArchRule NO_TRANSACTIONAL_METHODS_IN_API = noMethods()
            .that().areDeclaredInClassesThat().resideInAPackage("..api..")
            .should().beAnnotatedWith(Transactional.class)
            .orShould().beAnnotatedWith(jakarta.transaction.Transactional.class);

    private static final ArchRule NO_JTA_TRANSACTIONAL = noClasses()
            .should().dependOnClassesThat().haveFullyQualifiedName(jakarta.transaction.Transactional.class.getName());

    /** Q-NF-3: transactions are opened in domain services (Spring's annotation), never in controllers. */
    @Test
    void transactions_belongToTheDomainLayer() {
        NO_TRANSACTIONS_IN_API.check(CLASSES);
        NO_TRANSACTIONAL_METHODS_IN_API.allowEmptyShould(true).check(CLASSES);
        NO_JTA_TRANSACTIONAL.check(CLASSES);
    }

    @Test
    void transactionRules_detectMethodLevelAnnotations() {
        assertThat(violations(NO_TRANSACTIONAL_METHODS_IN_API, TransactionalController.class)).isEqualTo(2);
        assertThat(NO_JTA_TRANSACTIONAL.evaluate(importClasses(TransactionalController.class)).hasViolation())
                .isTrue();
    }

    // --- Entities ------------------------------------------------------------------------------------------------

    private static final DescribedPredicate<JavaClass> ENTITY = DescribedPredicate.describe("an entity or its base",
            type -> type.isAnnotatedWith(Entity.class) || type.isAnnotatedWith(MappedSuperclass.class));
    /**
     * A lazy reference is a proxy, a generated subclass. Hibernate builds none for a final class or a final getter or
     * setter: every reference is then loaded at once, one statement per row of a list. Any other final method would run
     * on the proxy itself and change its empty fields instead of the entity.
     */
    private static final ArchRule PROXYABLE_ENTITIES = CompositeArchRule
            .of(classes().that(ENTITY).should().notHaveModifier(JavaModifier.FINAL))
            .and(methods().that().areDeclaredInClassesThat(ENTITY).and().areNotPrivate().and().areNotStatic()
                    .should().notBeFinal());

    @Test
    void entities_canBeProxied() {
        PROXYABLE_ENTITIES.check(CLASSES);
    }

    @Test
    void entityRule_detectsFinalClassesAndMethods() {
        assertThat(violations(PROXYABLE_ENTITIES, FinalEntity.class)).isEqualTo(1);
        assertThat(violations(PROXYABLE_ENTITIES, FinalMethodEntities.Base.class, FinalMethodEntities.Concrete.class))
                .isEqualTo(2);
    }

    // --- Bulk updates (Q-SEC-10, Q-NF-2, L4) --------------------------------------------------------------------

    private static final ArchRule NO_BULK_UPDATES = noMethods()
            .should().beAnnotatedWith(DescribedPredicate.describe("@Query with a JPQL bulk update",
                    ArchitectureTest::isBulkUpdate))
            .because("bulk updates bypass the audit columns and optimistic locking of BaseEntity");

    private static boolean isBulkUpdate(JavaAnnotation<?> annotation) {
        return annotation.getRawType().isEquivalentTo(Query.class)
                && String.valueOf(annotation.get("value").orElse("")).matches("(?is)\\s*update\\b.*");
    }

    private static final ArchRule NO_PROGRAMMATIC_BULK_CHANGES = noClasses()
            .should().callMethodWhere(DescribedPredicate.describe("executes a bulk update or delete",
                    ArchitectureTest::isProgrammaticBulkChange))
            .because("bulk updates bypass BaseEntity; bulk deletes use Spring Data @Modifying @Query(\"delete …\")");

    private static final Set<String> BULK_METHODS = Set.of("executeUpdate", "createCriteriaUpdate",
            "createCriteriaDelete", "createMutationQuery");

    private static boolean isProgrammaticBulkChange(JavaMethodCall call) {
        JavaClass owner = call.getTarget().getOwner();
        String name = call.getName();
        boolean jpaOrHibernate = owner.isAssignableTo(jakarta.persistence.Query.class)
                || owner.isAssignableTo(jakarta.persistence.EntityManager.class)
                || owner.isAssignableTo(jakarta.persistence.criteria.CriteriaBuilder.class)
                || owner.getPackageName().startsWith("org.hibernate");
        return jpaOrHibernate && BULK_METHODS.contains(name);
    }

    @Test
    void noBulkUpdateQueries() {
        NO_BULK_UPDATES.allowEmptyShould(true).check(CLASSES);
        NO_PROGRAMMATIC_BULK_CHANGES.check(CLASSES);
    }

    @Test // N3
    void programmaticBulkRule_detectsEntityManagerAndHibernateCalls() {
        assertThat(violations(NO_PROGRAMMATIC_BULK_CHANGES, EntityManagerBulkUpdates.class)).isEqualTo(5);
    }

    // --- Native SQL (CLAUDE.md "JPQL/Criteria only", H-b) -------------------------------------------------------

    /** The one class allowed to open a JDBC connection: it reads {@code DatabaseMetaData}, never SQL. */
    private static final String DATABASE_INFO_READER = ROOT + ".setting.persistence.DatabaseInfoReader";

    private static final ArchRule NO_JDBC_SQL = noClasses()
            .should().dependOnClassesThat().resideInAPackage("org.springframework.jdbc.core..")
            .orShould().dependOnClassesThat().areAssignableTo(Statement.class)
            .because("SQL is written in JPQL or Criteria only (JdbcTemplate, NamedParameterJdbcTemplate, JdbcClient, "
                    + "JDBC statements)");

    private static final ArchRule RAW_JDBC_ONLY_FOR_METADATA = noClasses()
            .that().doNotHaveFullyQualifiedName(DATABASE_INFO_READER)
            .should().dependOnClassesThat().areAssignableTo(Connection.class)
            .orShould().dependOnClassesThat().areAssignableTo(DataSource.class)
            .because("only " + DATABASE_INFO_READER + " reads the JDBC metadata");

    private static final ArchRule DATABASE_INFO_READER_READS_ONLY_METADATA = noClasses()
            .that().haveFullyQualifiedName(DATABASE_INFO_READER)
            .should().callMethodWhere(DescribedPredicate.describe("uses a connection for more than its metadata",
                    call -> call.getTarget().getOwner().isAssignableTo(Connection.class)
                            && !Set.of("getMetaData", "close").contains(call.getName())))
            .allowEmptyShould(true);

    private static final ArchRule NO_NATIVE_QUERY_CALLS = noClasses()
            .should().callMethodWhere(DescribedPredicate.describe("creates a native query or works on the connection",
                    ArchitectureTest::isNativeQueryCall));

    private static boolean isNativeQueryCall(JavaMethodCall call) {
        String owner = call.getTarget().getOwner().getPackageName();
        boolean jpaOrHibernate = owner.startsWith("jakarta.persistence") || owner.startsWith("org.hibernate");
        return jpaOrHibernate && call.getName().matches("(?i).*(native|storedprocedure).*|doWork|doReturningWork");
    }

    private static final ArchRule NO_NATIVE_QUERY_ANNOTATIONS = noClasses()
            .should().dependOnClassesThat(DescribedPredicate.describe("are annotations carrying SQL",
                    ArchitectureTest::isSqlAnnotation))
            .orShould(new ArchCondition<JavaClass>("declare @Query(nativeQuery = true)") {
                @Override
                public void check(JavaClass javaClass, ConditionEvents events) {
                    javaClass.getMethods().stream()
                            .filter(method -> method.tryGetAnnotationOfType(Query.class.getName())
                                    .flatMap(query -> query.get("nativeQuery")).map(Boolean.TRUE::equals)
                                    .orElse(false))
                            .forEach(method -> events.add(SimpleConditionEvent.satisfied(method,
                                    method.getFullName() + " declares a native query")));
                }
            });

    private static boolean isSqlAnnotation(JavaClass type) {
        String name = type.getName();
        return name.equals("org.springframework.data.jpa.repository.NativeQuery")
                || name.startsWith("jakarta.persistence.NamedNativeQuer")
                || name.startsWith("jakarta.persistence.SqlResultSetMapping")
                || name.startsWith("org.hibernate.annotations.SQL")
                || Set.of("Formula", "JoinFormula", "Subselect", "ColumnTransformer", "ColumnTransformers")
                        .contains(type.getSimpleName()) && type.getPackageName().equals("org.hibernate.annotations");
    }

    private static final ArchRule NO_NATIVE_SQL = CompositeArchRule.of(NO_BULK_UPDATES.allowEmptyShould(true))
            .and(NO_PROGRAMMATIC_BULK_CHANGES).and(NO_JDBC_SQL).and(RAW_JDBC_ONLY_FOR_METADATA)
            .and(DATABASE_INFO_READER_READS_ONLY_METADATA).and(NO_NATIVE_QUERY_CALLS).and(NO_NATIVE_QUERY_ANNOTATIONS);

    /** No native SQL, no database-specific functions (CLAUDE.md "Rules for all code"). */
    @Test
    void sql_isJpqlOrCriteriaOnly() {
        NO_NATIVE_SQL.check(CLASSES);
    }

    @ParameterizedTest // H-b
    @ValueSource(classes = {JdbcTemplateUser.class, NamedJdbcTemplateUser.class, JdbcClientUser.class,
        RawStatementUser.class, MetadataReaderElsewhere.class, EntityManagerNativeQuery.class,
        HibernateNativeQuery.class, NativeQueryRepository.class, NativeQueryAnnotationRepository.class,
        FormulaEntity.class, NamedNativeQueryEntity.class, SqlRestrictionEntity.class})
    void nativeSqlRules_detectEveryEscapeRoute(Class<?> fixture) {
        assertThat(NO_NATIVE_SQL.evaluate(importClasses(fixture)).hasViolation()).as(fixture.getName()).isTrue();
    }

    @Test
    void bulkUpdateRule_detectsUpdatesButAllowsDeletes() {
        assertThat(violations(NO_BULK_UPDATES, BulkUpdateRepository.class)).isEqualTo(1);
    }

    // --- Request DTOs (N6b) ---------------------------------------------------------------------------------------

    private static final Set<Class<?>> DECIMAL_CONSTRAINTS = Set.of(Amount.class, Factor.class, Price.class);

    private static final ArchRule REQUEST_COMPONENTS_ARE_SAFE = classes()
            .that().haveSimpleNameEndingWith("Request").and().areAssignableTo(Record.class)
            .should(new RequestComponentsCondition())
            .allowEmptyShould(true);

    /**
     * Walks a request record and everything reachable from it (nested value types of the same root package, element
     * and value types of collections, maps, {@code Optional}, arrays) by reflection: ArchUnit does not import type
     * annotations such as {@code List<@Amount BigDecimal>}.
     */
    private static final class RequestComponentsCondition extends ArchCondition<JavaClass> {

        RequestComponentsCondition() {
            super("have no primitive components, exactly one of @Amount, @Factor, @Price on every BigDecimal (also as "
                    + "type argument) and @Valid on every nested value type, transitively");
        }

        @Override
        public void check(JavaClass request, ConditionEvents events) {
            String rootPackage = request.getPackageName().startsWith(ROOT) ? ROOT
                    : request.getPackageName().split("\\.")[0]; // fixtures
            new Walk(rootPackage, message -> events.add(SimpleConditionEvent.violated(request, message)))
                    .fields(request.reflect(), request.reflect().getName());
        }

        private record Walk(String rootPackage, Consumer<String> violation, Set<Class<?>> visited) {

            Walk(String rootPackage, Consumer<String> violation) {
                this(rootPackage, violation, new HashSet<>());
            }

            void fields(Class<?> type, String path) {
                if (!visited.add(type)) {
                    return; // cycle or already checked
                }
                for (Field field : type.getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) {
                        type(field.getAnnotatedType(), annotationTypes(field.getDeclaredAnnotations()),
                                path + "." + field.getName(), false);
                    }
                }
            }

            void type(AnnotatedType type, Set<Class<?>> declared, String path, boolean cascadedBefore) {
                Set<Class<?>> annotations = new HashSet<>(declared);
                annotations.addAll(annotationTypes(type.getAnnotations()));
                boolean cascaded = cascadedBefore || annotations.contains(Valid.class);
                switch (type) {
                    case AnnotatedParameterizedType parameterized -> {
                        for (AnnotatedType argument : parameterized.getAnnotatedActualTypeArguments()) {
                            type(argument, Set.of(), path + "<>", cascaded);
                        }
                    }
                    case AnnotatedArrayType array ->
                        type(array.getAnnotatedGenericComponentType(), Set.of(), path + "[]", cascaded);
                    case AnnotatedWildcardType wildcard -> {
                        for (AnnotatedType bound : wildcard.getAnnotatedUpperBounds()) {
                            type(bound, Set.of(), path, cascaded);
                        }
                    }
                    default -> {
                        if (type.getType() instanceof Class<?> raw) {
                            leaf(raw, annotations, path, cascaded);
                        }
                    }
                }
            }

            private void leaf(Class<?> raw, Set<Class<?>> annotations, String path, boolean cascaded) {
                if (raw.isPrimitive()) {
                    violation.accept(path + " is primitive: a missing value would silently become 0/false");
                } else if (raw == BigDecimal.class) {
                    if (annotations.stream().filter(DECIMAL_CONSTRAINTS::contains).count() != 1) {
                        violation.accept(path + " needs exactly one of @Amount, @Factor, @Price");
                    }
                } else if (raw.getName().startsWith(rootPackage + ".") && !raw.isEnum()) {
                    if (!cascaded) {
                        violation.accept(path + " is not validated: add @Valid");
                    }
                    fields(raw, path);
                }
            }

            private static Set<Class<?>> annotationTypes(Annotation[] annotations) {
                Set<Class<?>> types = new HashSet<>();
                for (Annotation annotation : annotations) {
                    types.add(annotation.annotationType());
                }
                return types;
            }
        }
    }

    @Test // N6b, L-A
    void requestRecords_haveNoPrimitivesAndConstrainedDecimals() {
        REQUEST_COMPONENTS_ARE_SAFE.check(CLASSES);
    }

    @Test // N6b, L-A: nested records, type arguments (also of Patch), arrays and cycles
    void requestRule_detectsPrimitivesAndUnconstrainedDecimals() {
        assertThat(violations(REQUEST_COMPONENTS_ARE_SAFE, InvalidRequests.class.getDeclaredClasses()))
                .isEqualTo(11);
    }

    // --- Endpoint access (Q-SEC-1, Q-SEC-5, API-C-11) ---------------------------------------------------------------

    private static final List<Class<? extends Annotation>> ACCESS_ANNOTATIONS = List.of(RequiresPermission.class,
            AuthenticatedEndpoint.class, PublicEndpoint.class);

    /** Q-SEC-1: the only endpoints without sign-in, as {@code Class#method}. Keep this list short. */
    private static final Set<String> PUBLIC_ENDPOINTS = Set.of(
            ROOT + ".security.api.AuthController#login",
            ROOT + ".security.api.AuthController#issueToken",
            ROOT + ".security.api.PairingController#redeemPairingCode",
            ROOT + ".i18n.api.TextDeliveryController#texts",
            ROOT + ".i18n.api.LanguageController#languages",
            // W01.1: the APK is installed from the sign-in page, before any sign-in is possible on the phone.
            ROOT + ".delivery.api.AppDownloadController#download");

    /** W01.3: the only endpoints a user may call before the forced password change. */
    private static final Set<String> CALLABLE_DURING_PASSWORD_CHANGE = Set.of(
            ROOT + ".security.api.MeController#me",
            ROOT + ".security.api.MeController#changePassword",
            ROOT + ".security.api.AuthController#logout",
            ROOT + ".security.api.OwnTokensController#revokeOwnToken");

    /** The error page ({@link ErrorController}) renders the errors of all requests and is exempt. */
    private static final ArchRule ENDPOINTS_DECLARE_THEIR_ACCESS = methods()
            .that().areMetaAnnotatedWith(RequestMapping.class)
            .and().areDeclaredInClassesThat().areNotAssignableTo(ErrorController.class)
            .should(new ArchCondition<JavaMethod>("carry exactly one of @RequiresPermission, @AuthenticatedEndpoint, "
                    + "@PublicEndpoint; @PublicEndpoint and allowPendingPasswordChange only on the allow-lists") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    long rules = ACCESS_ANNOTATIONS.stream().filter(method::isAnnotatedWith).count();
                    String name = method.getOwner().getName() + "#" + method.getName();
                    if (rules != 1) {
                        events.add(SimpleConditionEvent.violated(method, name + " has " + rules + " access rules"));
                    }
                    if (method.isAnnotatedWith(RequiresPermission.class)) {
                        Permission[] permissions = method.getAnnotationOfType(RequiresPermission.class).value();
                        if (permissions.length == 0
                                || Stream.of(permissions).distinct().count() != permissions.length) {
                            events.add(SimpleConditionEvent.violated(method, name + " must list at least one "
                                    + "permission, each once"));
                        }
                    }
                    if (method.isAnnotatedWith(PublicEndpoint.class) && !PUBLIC_ENDPOINTS.contains(name)) {
                        events.add(SimpleConditionEvent.violated(method, name + " is public but not on the allow-list "
                                + "ArchitectureTest.PUBLIC_ENDPOINTS"));
                    }
                    if (method.isAnnotatedWith(AuthenticatedEndpoint.class)
                            && method.getAnnotationOfType(AuthenticatedEndpoint.class).allowPendingPasswordChange()
                            && !CALLABLE_DURING_PASSWORD_CHANGE.contains(name)) {
                        events.add(SimpleConditionEvent.violated(method, name + " allows a pending password change but "
                                + "is not on the allow-list ArchitectureTest.CALLABLE_DURING_PASSWORD_CHANGE"));
                    }
                }
            });

    /** API-C-11: every endpoint checks its permission or is explicitly open. */
    @Test
    void endpoints_declareExactlyOneAccessRule() {
        ENDPOINTS_DECLARE_THEIR_ACCESS.check(CLASSES);
    }

    @Test // API-C-11; any-of permissions: none listed and duplicates are violations too
    void endpointAccessRule_detectsMissingDoubleAndUnlistedRules() {
        assertThat(violations(ENDPOINTS_DECLARE_THEIR_ACCESS, EndpointAccess.class, CustomErrorController.class))
                .isEqualTo(6);
    }

    // --- Sortable fields (API-C-4, M1-B0 (3)) ---------------------------------------------------------------------

    /**
     * A list endpoint names its sort properties in {@link SortableFields}, the one source of the check
     * ({@code Paging.toPageable}) and of the documentation; the annotation belongs to nothing else.
     */
    private static final ArchRule LIST_ENDPOINTS_DECLARE_SORTABLE_FIELDS = methods()
            .that(DescribedPredicate.describe("are endpoints or declare sortable fields", method ->
                    method.isMetaAnnotatedWith(RequestMapping.class) || method.isAnnotatedWith(SortableFields.class)))
            .should(new ArchCondition<JavaMethod>("declare @SortableFields exactly when they are endpoints taking a "
                    + "PageQuery") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    boolean paged = method.isMetaAnnotatedWith(RequestMapping.class) && method.getRawParameterTypes()
                            .stream().anyMatch(type -> type.isEquivalentTo(PageQuery.class));
                    if (paged != method.isAnnotatedWith(SortableFields.class)) {
                        events.add(SimpleConditionEvent.violated(method, method.getFullName() + (paged
                                ? " takes a PageQuery without @SortableFields"
                                : " declares @SortableFields but is no endpoint taking a PageQuery")));
                    }
                }
            });

    @Test
    void listEndpoints_declareTheirSortableFields() {
        LIST_ENDPOINTS_DECLARE_SORTABLE_FIELDS.check(CLASSES);
    }

    @Test
    void sortableFieldsRule_detectsMissingAndMisplacedAnnotations() {
        assertThat(violations(LIST_ENDPOINTS_DECLARE_SORTABLE_FIELDS, ListEndpoints.class)).isEqualTo(3);
    }

    /**
     * Q-SEC-3, D15, D22: a token must not leave credentials or rights behind that outlive its revocation. Session-only
     * ({@code sessionOnly = true}) are exactly
     * <ul>
     *   <li>every handler method other than {@code GET} of the user administration: controllers mapped under
     *       {@link #USER_ADMINISTRATION_PATHS} (users, their passwords and tokens, roles), so that a new write endpoint
     *       cannot be forgotten;</li>
     *   <li>the credential endpoints outside it in {@link #SESSION_ONLY_ENDPOINTS}.</li>
     * </ul>
     */
    private static final List<String> USER_ADMINISTRATION_PATHS = List.of("/api/v1/users", "/api/v1/roles");

    /** The endpoints outside the user administration that mint credentials (own tokens, pairing codes). */
    private static final Set<String> SESSION_ONLY_ENDPOINTS = Set.of(
            ROOT + ".security.api.OwnTokensController#createOwnToken",
            ROOT + ".security.api.PairingController#createPairingCode");

    private static final ArchRule SESSION_ONLY_EXACTLY_ON_THE_ALLOW_LIST = methods()
            .that().areMetaAnnotatedWith(RequestMapping.class)
            .should(new ArchCondition<JavaMethod>("carry sessionOnly = true exactly when a write of the user "
                    + "administration or on the allow-list ArchitectureTest.SESSION_ONLY_ENDPOINTS") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    String name = method.getOwner().getName() + "#" + method.getName();
                    boolean sessionOnly = method.isAnnotatedWith(AuthenticatedEndpoint.class)
                            && method.getAnnotationOfType(AuthenticatedEndpoint.class).sessionOnly()
                            || method.isAnnotatedWith(RequiresPermission.class)
                            && method.getAnnotationOfType(RequiresPermission.class).sessionOnly();
                    boolean required = isUserAdministrationWrite(method) || SESSION_ONLY_ENDPOINTS.contains(name);
                    if (sessionOnly != required) {
                        events.add(SimpleConditionEvent.violated(method, name + (sessionOnly
                                ? " is session-only but neither a write of the user administration nor on the "
                                        + "allow-list"
                                : " changes the user administration or mints credentials but is not session-only")));
                    }
                }
            });

    /**
     * A handler method other than {@code GET} whose combined path (class-level prefix, if any, plus the method's own
     * path) lies under {@link #USER_ADMINISTRATION_PATHS}.
     */
    private static boolean isUserAdministrationWrite(JavaMethod method) {
        RequestMapping methodMapping = AnnotatedElementUtils.findMergedAnnotation(method.reflect(),
                RequestMapping.class);
        if (methodMapping == null) {
            return false;
        }
        boolean read = Arrays.asList(methodMapping.method()).equals(List.of(RequestMethod.GET));
        return !read && combinedPaths(method.getOwner().reflect(), methodMapping).stream()
                .anyMatch(path -> USER_ADMINISTRATION_PATHS.stream().anyMatch(
                        prefix -> path.equals(prefix) || path.startsWith(prefix + "/")));
    }

    /** Every path a handler method is mapped to: each class-level path combined with each path of the method. */
    private static List<String> combinedPaths(Class<?> controller, RequestMapping methodMapping) {
        RequestMapping classMapping = AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class);
        List<String> prefixes = classMapping == null ? List.of("") : pathsOf(classMapping);
        List<String> paths = pathsOf(methodMapping);
        return prefixes.stream().flatMap(prefix -> paths.stream().map(path -> (prefix + path).replaceAll("/{2,}", "/")))
                .toList();
    }

    /** The paths of a mapping, each with a leading slash; the empty path when none is given. */
    private static List<String> pathsOf(RequestMapping mapping) {
        List<String> paths = Stream.concat(Arrays.stream(mapping.value()), Arrays.stream(mapping.path())).distinct()
                .map(path -> path.isEmpty() || path.startsWith("/") ? path : "/" + path).toList();
        return paths.isEmpty() ? List.of("") : paths;
    }

    @Test // Q-SEC-3, D15
    void credentialEndpoints_areSessionOnly() {
        SESSION_ONLY_EXACTLY_ON_THE_ALLOW_LIST.check(CLASSES);
    }

    @Test // Q-SEC-3
    void sessionOnlyRule_detectsUnlistedSessionOnlyEndpoints() {
        assertThat(violations(SESSION_ONLY_EXACTLY_ON_THE_ALLOW_LIST, SessionOnlyEndpoints.class)).isEqualTo(2);
    }

    @Test // D15, D22: a write of the user administration without sessionOnly, a session-only read
    void sessionOnlyRule_detectsUserAdministrationWritesOpenToTokens() {
        assertThat(violations(SESSION_ONLY_EXACTLY_ON_THE_ALLOW_LIST, UserAdministrationEndpoints.class))
                .isEqualTo(2);
    }

    @Test // D15, D22: the path under the user administration may sit on the method, alone or after a class prefix
    void sessionOnlyRule_judgesTheCombinedPath() {
        assertThat(violations(SESSION_ONLY_EXACTLY_ON_THE_ALLOW_LIST, UserAdministrationEndpoints.PathOnTheMethod.class,
                UserAdministrationEndpoints.PrefixAndMethodPath.class,
                UserAdministrationEndpoints.PrefixWithTrailingSlash.class)).isEqualTo(3);
    }

    // --- Configuration classes (Q-QA-2 coverage exclusion, L8) --------------------------------------------------

    private static final ArchRule CONFIG_IN_CONFIG_PACKAGE = classes().that().haveSimpleNameEndingWith("Config")
            .should().resideInAPackage("..config..");

    private static final ArchRule CONFIG_IS_SPRING_CONFIGURATION = classes()
            .that().resideInAPackage("..config..").and().haveSimpleNameEndingWith("Config")
            .should().beMetaAnnotatedWith(Configuration.class);

    private static final DescribedPredicate<JavaClass> CONFIG_CLASSES = DescribedPredicate.describe(
            "are *Config classes", owner -> owner.getSimpleName().endsWith("Config"));

    /** Any visibility; only compiler-generated lambda bodies are exempt (they belong to a {@code @Bean} method). */
    private static final ArchRule CONFIG_HAS_ONLY_BEAN_METHODS = methods()
            .that().areDeclaredInClassesThat(CONFIG_CLASSES)
            .and().doNotHaveModifier(JavaModifier.SYNTHETIC)
            .should().beAnnotatedWith(Bean.class);

    /** L-B: no state; dependencies come in as {@code @Bean} method parameters. */
    private static final ArchRule CONFIG_HAS_ONLY_CONSTANTS = fields()
            .that().areDeclaredInClassesThat(CONFIG_CLASSES)
            .should().beStatic().andShould().beFinal()
            .because("dependencies come in as @Bean method parameters")
            .allowEmptyShould(true);

    /** L-B: only the implicit default constructor (no parameters, nothing but the call of super()). */
    private static final ArchRule CONFIG_HAS_NO_DECLARED_CONSTRUCTOR = constructors()
            .that().areDeclaredInClassesThat(CONFIG_CLASSES)
            .should(new ArchCondition<JavaConstructor>("be the implicit default constructor") {
                @Override
                public void check(JavaConstructor constructor, ConditionEvents events) {
                    boolean implicit = constructor.getRawParameterTypes().isEmpty()
                            && constructor.getAccessesFromSelf().size() == 1
                            && constructor.getConstructorCallsFromSelf().size() == 1;
                    if (!implicit) {
                        events.add(SimpleConditionEvent.violated(constructor, constructor.getFullName()
                                + " is declared: inject dependencies as @Bean method parameters, keep no state"));
                    }
                }
            });

    private static final ArchRule CONFIG_HAS_NO_NESTED_CLASSES = noClasses()
            .should(new ArchCondition<JavaClass>("be nested in a *Config class") {
                @Override
                public void check(JavaClass javaClass, ConditionEvents events) {
                    javaClass.getEnclosingClass()
                            .filter(enclosing -> enclosing.getSimpleName().endsWith("Config"))
                            .ifPresent(enclosing -> events.add(SimpleConditionEvent.satisfied(javaClass,
                                    javaClass.getName() + " is nested in " + enclosing.getName())));
                }
            });

    /** *Config classes are excluded from coverage, so they must not contain logic. */
    @Test
    void configClasses_containOnlyBeanDefinitions() {
        CONFIG_IN_CONFIG_PACKAGE.check(CLASSES);
        CONFIG_IS_SPRING_CONFIGURATION.check(CLASSES);
        CONFIG_HAS_ONLY_BEAN_METHODS.check(CLASSES);
        CONFIG_HAS_NO_NESTED_CLASSES.check(CLASSES);
        CONFIG_HAS_ONLY_CONSTANTS.check(CLASSES);
        CONFIG_HAS_NO_DECLARED_CONSTRUCTOR.check(CLASSES);
    }

    @Test
    void configRules_detectViolations() {
        assertThat(violations(CONFIG_IN_CONFIG_PACKAGE, MisplacedConfig.class)).isEqualTo(1);
        assertThat(violations(CONFIG_IS_SPRING_CONFIGURATION, PlainConfig.class, LogicConfig.class)).isEqualTo(1);
        assertThat(violations(CONFIG_HAS_ONLY_BEAN_METHODS, LogicConfig.class)).isEqualTo(2);
        assertThat(violations(CONFIG_HAS_NO_NESTED_CLASSES, LogicConfig.class, LogicConfig.Calculator.class))
                .isEqualTo(1);
    }

    @Test // L-B: no state, no constructor logic, no constructor injection
    void configRules_detectStateAndConstructors() {
        ArchRule all = CompositeArchRule.of(CONFIG_IN_CONFIG_PACKAGE).and(CONFIG_IS_SPRING_CONFIGURATION)
                .and(CONFIG_HAS_ONLY_BEAN_METHODS).and(CONFIG_HAS_NO_NESTED_CLASSES).and(CONFIG_HAS_ONLY_CONSTANTS)
                .and(CONFIG_HAS_NO_DECLARED_CONSTRUCTOR);
        assertThat(violations(all, StatefulConfig.class)).isEqualTo(2);
        assertThat(violations(all, ConstructorLogicConfig.class)).isEqualTo(1);
        assertThat(violations(all, LogicConfig.class, PlainConfig.class)).isEqualTo(3); // implicit constructors pass
    }

    private static int violations(ArchRule rule, Class<?>... fixtures) {
        return rule.evaluate(importClasses(fixtures)).getFailureReport().getDetails().size();
    }

    private static JavaClasses importClasses(Class<?>... fixtures) {
        return new ClassFileImporter().importClasses(fixtures);
    }
}
