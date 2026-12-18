package de.tiktak.grocman.testsupport;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

/**
 * Marks an integration test (class name {@code *IT}, Q-QA-4): full Spring context with {@code MockMvc} against the
 * database chosen by the system property {@code grocman.test.database} ({@code h2}, {@code mariadb},
 * {@code postgres}); see {@link TestDatabaseInitializer}. Liquibase builds the schema in every variant.
 * Tests share one database per JVM: never rely on other tests' data, use unique values.
 * Every endpoint needs a user: act as one with {@link TestUsers} (autowire it for real sign-ins, or use its static
 * cheap variant).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ContextConfiguration(initializers = TestDatabaseInitializer.class)
@Import(TestUsers.class)
public @interface IntegrationTest {
}
