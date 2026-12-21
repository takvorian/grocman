package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.security.persistence.LoginStateRepository;
import de.tiktak.grocman.security.persistence.RoleRepository;
import de.tiktak.grocman.security.persistence.UserAccountRepository;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Q-SEC-6, Q-SEC-8, Q-I18N-7: instances starting at once on an empty database create the shipped roles and the first
 * administrator exactly once, and every start ends without error (Q-SEC-8, W24.4: the administrator can sign in). Runs on a database of its own (on H2, MariaDB and
 * PostgreSQL), because it empties the security tables, which the shared test database must never lose.
 */
@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = SecurityFirstStartIT.FirstStartDatabase.class)
class SecurityFirstStartIT {

    private static final int PARALLEL_STARTS = 8;
    private static final int ROUNDS = 3;

    /** The database of this test only. */
    public static class FirstStartDatabase extends TestDatabaseInitializer {

        public FirstStartDatabase() {
            super("grocman_first_start");
        }
    }

    @Autowired
    private SecurityBootstrap bootstrap;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private UserAccountRepository users;

    @Autowired
    private LoginStateRepository loginStates;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Value("${grocman.admin.username}")
    private String adminUsername;

    @Test
    void concurrentFirstStarts_createRolesAndAdministratorOnce() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            emptySecurityTables();
            parallelStarts();

            new TransactionTemplate(transactionManager).executeWithoutResult(status -> assertInstalledOnce());
        }
    }

    /** The shipped roles once each, and the configured administrator as the only user, able to sign in (W24.4). */
    private void assertInstalledOnce() {
        assertThat(roles.findAll()).extracting(role -> role.getSystemKey().orElseThrow())
                .containsExactlyInAnyOrder(SystemRole.values());
        assertThat(users.findAll()).singleElement().satisfies(admin -> {
            assertThat(admin.getUsername()).isEqualTo(adminUsername);
            assertThat(admin.isActive()).isTrue();
            assertThat(admin.getPasswordHash()).isPresent();
            assertThat(admin.getRoles()).extracting(role -> role.getSystemKey().orElseThrow())
                    .containsExactly(SystemRole.ADMINISTRATOR);
            assertThat(admin.isSignInAdministrator()).as("W24.4: an administrator who can sign in").isTrue();
        });
    }

    private void emptySecurityTables() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            loginStates.deleteAll();
            users.deleteAll();
            roles.deleteAll();
        });
    }

    private void parallelStarts() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(PARALLEL_STARTS)) {
            List<Future<?>> starts = IntStream.range(0, PARALLEL_STARTS).<Future<?>>mapToObj(index ->
                    executor.submit(() -> {
                        start.await();
                        bootstrap.initialize();
                        return null;
                    })).toList();
            start.countDown();
            for (Future<?> finished : starts) {
                finished.get();
            }
        }
    }
}
