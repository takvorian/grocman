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
 * Like {@link IntegrationTest}, but with a database of its own ({@value OwnDatabaseInitializer#DATABASE}) on the same
 * database system: for rules about the whole installation that the shared database cannot show, such as "the last
 * administrator" (W24.4), where the bootstrap administrator {@code admin} of the shared database must never be
 * touched. The own database has its own bootstrap administrator, which these tests may change. Only one test class
 * should use it; its tests share the database.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ContextConfiguration(initializers = OwnDatabaseInitializer.class)
@Import(TestUsers.class)
public @interface OwnDatabaseIntegrationTest {
}
