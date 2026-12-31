package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import de.tiktak.grocman.barcode.domain.LookupOutcome.Found;
import de.tiktak.grocman.barcode.domain.ProviderDraft.Header;
import de.tiktak.grocman.barcode.domain.ProviderDraft.Path;
import de.tiktak.grocman.barcode.persistence.BarcodeProviderRepository;
import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.setting.domain.SecretCipher;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Q-SEC-9, FM-BC-6: a service is asked with the settings of one committed state. An administrator replaces all of them
 * between two of the statements that read the row (with the address), the headers and the paths: a registry of the
 * test's own, transactional like the real one, gets a repository and secrets that make the change at that point.
 *
 * <p>The default isolation of H2 and PostgreSQL shows each statement the newest state, so there a reader without a
 * view of its own sends the new secret to the old address. MariaDB's default gives one view per transaction: there that
 * test passes with and without the isolation the registry asks for, and shows that it does no harm.
 */
@IntegrationTest
@Import(FakeWeb.class)
class ProviderStateIT {

    private static final String HEADER = "X-Access";
    private static final Runnable NOTHING = () -> { };

    /** The ways to a service that can be asked: of a search, and of the test request (W23.3). */
    private enum Reading {
        ACTIVE {
            @Override
            ReadyProvider read(ProviderRegistry registry, long id) {
                return registry.active().stream().filter(provider -> provider.id() == id).findFirst().orElseThrow();
            }
        },
        GET {
            @Override
            ReadyProvider read(ProviderRegistry registry, long id) {
                return registry.get(id);
            }
        };

        abstract ReadyProvider read(ProviderRegistry registry, long id);
    }

    /** Where the change comes. */
    private enum Gap {
        /** The rows have been read, neither headers nor paths. */
        AFTER_THE_ROWS,
        /** The registry decrypts the headers it has read, and has not asked for the paths. */
        AFTER_THE_HEADERS
    }

    @Autowired
    private BarcodeProviderRepository rows;
    @Autowired
    private List<BarcodeLookupProvider> services;
    @Autowired
    private ServiceRequests requests;
    @Autowired
    private SecretCipher cipher;
    @Autowired
    private BuildProperties build;
    @Autowired
    private AutowireCapableBeanFactory beans;
    @Autowired
    private BarcodeProviderService providers;
    @Autowired
    private ProviderCalls calls;
    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private FakeWeb web;

    private final String name = "Service " + UUID.randomUUID();
    /** Each run once, in its gap. */
    private final AtomicReference<Runnable> afterTheRows = new AtomicReference<>(NOTHING);
    private final AtomicReference<Runnable> afterTheHeaders = new AtomicReference<>(NOTHING);
    private ProviderRegistry registry;

    @BeforeEach
    void setUp() {
        web.reset();
        BarcodeProviderRepository observed = mock(BarcodeProviderRepository.class, delegatesTo(rows));
        doAnswer(call -> read(rows.findAllByOrderBySortOrderAscIdAsc()))
                .when(observed).findAllByOrderBySortOrderAscIdAsc();
        doAnswer(call -> read(rows.findById(call.getArgument(0)))).when(observed).findById(any());
        ProviderSecrets secrets = new ProviderSecrets(cipher) {
            @Override
            @Nullable String value(long providerId, StoredHeader header) {
                afterTheHeaders.getAndSet(NOTHING).run();
                return super.value(providerId, header);
            }
        };
        registry = (ProviderRegistry) beans.initializeBean(
                new ProviderRegistry(observed, services, requests, secrets, build), "observedRegistry");
    }

    private <T> T read(T result) {
        afterTheRows.getAndSet(NOTHING).run();
        return result;
    }

    @AfterEach
    void removeTheService() {
        web.reset();
    }

    @ParameterizedTest // Q-SEC-9, FM-BC-6: neither secret goes to the address of the other state
    @CsvSource({"ACTIVE, AFTER_THE_ROWS", "ACTIVE, AFTER_THE_HEADERS", "GET, AFTER_THE_ROWS", "GET, AFTER_THE_HEADERS"})
    void settingsReplacedWhileReading_areUsedAllOrNone(Reading reading, Gap gap) {
        ProviderView created = providers.create(draft("old", 3));
        TransactionTemplate administrator = new TransactionTemplate(transactions);
        administrator.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        AtomicReference<Runnable> change = gap == Gap.AFTER_THE_ROWS ? afterTheRows : afterTheHeaders;
        change.set(() -> administrator.executeWithoutResult(status ->
                providers.update(created.id(), created.version(), draft("new", 9))));

        ReadyProvider during = reading.read(registry, created.id());
        ReadyProvider afterwards = reading.read(registry, created.id());

        assertThat(change).as("the change was made").hasValue(NOTHING);
        assertThat(asked(during)).isEqualTo("old.example.org key=old-key header=old-header PT3S by old");
        assertThat(during.version()).isEqualTo(created.version());
        assertThat(asked(afterwards)).isEqualTo("new.example.org key=new-key header=new-header PT9S by new");
    }

    @ParameterizedTest // Q-SEC-9: the isolation of the caller's transaction would decide what each statement sees
    @EnumSource(value = Isolation.class, names = {"DEFAULT", "READ_UNCOMMITTED", "READ_COMMITTED"})
    void readingInsideATransactionWithoutOneView_isRefused(Isolation isolation) {
        TransactionTemplate caller = new TransactionTemplate(transactions);
        caller.setIsolationLevel(isolation.value());

        assertThatThrownBy(() -> caller.executeWithoutResult(status -> registry.active()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("REPEATABLE_READ");
        assertThatThrownBy(() -> caller.executeWithoutResult(status -> registry.get(1)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("REPEATABLE_READ");
    }

    @Test // Q-SEC-9: a transaction of the caller that has one view is as good
    void readingInsideARepeatableReadTransaction_isAccepted() {
        ProviderView created = providers.create(draft("old", 3));
        TransactionTemplate caller = new TransactionTemplate(transactions);
        caller.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);

        caller.executeWithoutResult(status -> {
            assertThat(registry.active()).extracting(ReadyProvider::id).contains(created.id());
            assertThat(registry.get(created.id()).name()).isEqualTo(name);
        });
    }

    private ProviderDraft draft(String state, int timeoutSeconds) {
        return new ProviderDraft(name, true, timeoutSeconds, null,
                "https://" + state + ".example.org/{barcode}?key={key}", Patch.of(state + "-key"),
                List.of(new Header(HEADER, Patch.of(state + "-header"))),
                List.of(new Path(LookupField.NAME, "$." + state)));
    }

    /** What the service is sent, and which of its fields is read. */
    private String asked(ReadyProvider provider) {
        String answer = "{\"old\":\"by old\",\"new\":\"by new\"}";
        web.answer("old.example.org", 200, answer);
        web.answer("new.example.org", 200, answer);
        LookupOutcome outcome = calls.ask(provider, BarcodeFixtures.ANY).outcome();
        WebCall request = web.requests().getLast();
        return request.address().getHost() + " " + request.address().getQuery() + " header="
                + request.headers().get(HEADER) + " " + request.timeout() + " "
                + (outcome instanceof Found found ? found.product().name() : outcome);
    }
}
