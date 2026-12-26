package de.tiktak.grocman.barcode.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import de.tiktak.grocman.barcode.domain.LookupOutcome.Failed;
import de.tiktak.grocman.barcode.domain.LookupOutcome.Found;
import de.tiktak.grocman.barcode.domain.ProviderDraft.Header;
import de.tiktak.grocman.barcode.domain.ProviderDraft.Path;
import de.tiktak.grocman.barcode.persistence.BarcodeProviderRepository;
import de.tiktak.grocman.common.api.Patch;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Q-SEC-9, FM-BC-3, FM-BC-6: secrets that no longer decrypt, and changes while an answer arrives. */
@IntegrationTest
@Import(FakeWeb.class)
class StoredSecretsIT {

    private static final String KEY = "the-key";
    private static final ServiceProduct PRODUCT = new ServiceProduct("Rice", null, null, List.of(), null, null, null);

    @Autowired
    private BarcodeProviderService providers;

    @Autowired
    private BarcodeProviderRepository rows;

    @Autowired
    private ProviderRegistry registry;

    @Autowired
    private ProviderCalls calls;

    @Autowired
    private ProviderSecrets secrets;

    @Autowired
    private LookupCache cache;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private FakeWeb web;

    @BeforeEach
    void setUp() {
        web.reset();
    }

    private static ProviderDraft draft(String name, Patch<String> key, Patch<String> headerValue) {
        return new ProviderDraft(name, true, 3, null, "https://api.example.org/{barcode}?key={key}", key,
                List.of(new Header("X-Access", headerValue)), List.of(new Path(LookupField.NAME, "$.name")));
    }

    private ProviderView create() {
        return providers.create(draft("Service " + UUID.randomUUID(), Patch.of(KEY), Patch.of("the-value")));
    }

    /** Puts the secrets of one service into the row of another, as a changed secret key would leave them. */
    private ProviderView withSecretsOf(ProviderView other, boolean key, boolean header) {
        ProviderView created = create();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            BarcodeProvider from = rows.findById(other.id()).orElseThrow();
            BarcodeProvider row = rows.findById(created.id()).orElseThrow();
            if (key) {
                row.setEncryptedKey(from.getEncryptedKey());
            }
            if (header) {
                row.configure(row.getAddress(), from.getHeaders(), row.getPaths());
            }
        });
        return providers.get(created.id());
    }

    private void assertNotAsked(ProviderView view) {
        assertThat(calls.ask(registry.get(view.id()), BarcodeFixtures.ANY).outcome())
                .isEqualTo(new Failed(LookupFailure.KEY_MISSING));
        assertThat(web.requests()).isEmpty();
    }

    @Test // each value is bound to its service: copied into another row it does not decrypt
    void aKeyThatDoesNotDecrypt_countsAsNotSet() {
        ProviderView view = withSecretsOf(create(), true, false);

        assertThat(secrets.key(rows.findById(view.id()).orElseThrow())).isEmpty();
        assertThat(view.needsKey()).isTrue();
        assertThat(view.keyStored()).isFalse();
        assertThat(view.headers()).containsExactly(new ProviderView.Header("X-Access", true));
        assertNotAsked(view);
    }

    @Test // the service is not asked without its header
    void aHeaderThatDoesNotDecrypt_blocksTheRequest() {
        ProviderView view = withSecretsOf(create(), false, true);

        assertThat(view.keyStored()).isTrue();
        assertThat(view.headers()).containsExactly(new ProviderView.Header("X-Access", false));
        assertNotAsked(view);
    }

    @ParameterizedTest // W23.3: the other settings can change, above all "active"; the loss stays visible
    @CsvSource({"true, false", "false, true", "true, true"})
    void aLostSecret_doesNotBlockTheOtherSettings(boolean keyLost, boolean headerLost) {
        ProviderView view = withSecretsOf(create(), keyLost, headerLost);
        ProviderDraft kept = draft("Renamed " + UUID.randomUUID(), Patch.absent(), Patch.absent());

        ProviderView renamed = providers.update(view.id(), view.version(), kept);
        ProviderView switchedOff = providers.update(view.id(), renamed.version(), new ProviderDraft(kept.name(), false,
                9, null, kept.address(), kept.key(), kept.headers(), kept.paths()));

        assertThat(renamed.name()).isEqualTo(kept.name());
        assertThat(renamed.active()).isTrue();
        assertThat(switchedOff.active()).isFalse();
        assertThat(switchedOff.timeoutSeconds()).isEqualTo(9);
        assertThat(List.of(renamed, switchedOff)).allSatisfy(saved -> {
            assertThat(saved.keyStored()).isEqualTo(!keyLost);
            assertThat(saved.headers()).containsExactly(new ProviderView.Header("X-Access", !headerLost));
        });
        assertNotAsked(switchedOff);
    }

    @Test // Q-SEC-9: a lost secret may come back with the old secret key, so it does not move to another server either
    void aLostSecret_isNotKeptForAnotherServer() {
        ProviderView view = withSecretsOf(create(), true, true);
        ProviderDraft kept = draft(view.name(), Patch.absent(), Patch.absent());

        assertThatThrownBy(() -> providers.update(view.id(), view.version(), new ProviderDraft(kept.name(), true, 3,
                null, "https://other.example.org/{barcode}?key={key}", kept.key(), kept.headers(), kept.paths())))
                .isInstanceOfSatisfying(ValidationException.class, invalid -> assertThat(invalid.getViolations())
                        .extracting(FieldViolation::field, FieldViolation::code)
                        .containsExactlyInAnyOrder(tuple("key", "SECRET_REENTER"),
                                tuple("headers[0].value", "SECRET_REENTER")));
    }

    @Test // W23.4: entered again, the service works
    void aLostSecret_canBeEnteredAgain() {
        ProviderView view = withSecretsOf(create(), true, true);

        ProviderView entered = providers.update(view.id(), view.version(),
                draft(view.name(), Patch.of(KEY), Patch.of("the-value")));

        assertThat(entered.keyStored()).isTrue();
        assertThat(entered.headers()).containsExactly(new ProviderView.Header("X-Access", true));
        assertThat(registry.get(view.id()).lacksSecret()).isFalse();
    }

    private void storeAnswer(ProviderView askedWith) {
        cache.store(List.of(askedWith.id()), askedWith.id(), askedWith.version(), BarcodeFixtures.ANY,
                new Found(PRODUCT));
    }

    @Test // the answer comes just before the change: the change waits for it and forgets it
    void anAnswerStoredDuringAChange_isForgotten() throws Exception {
        ProviderView view = create();

        HeldTransactions.readCommitted(transactions).race(() -> storeAnswer(view), () -> providers.update(view.id(),
                view.version(), draft(view.name(), Patch.of("other"), Patch.absent())));

        assertThat(cache.find(BarcodeFixtures.ANY)).isEmpty();
    }

    @Test // the answer comes just after the change: it was asked for with the old settings
    void anAnswerOfTheOldSettings_isNotStoredAfterAChange() throws Exception {
        ProviderView view = create();

        HeldTransactions.readCommitted(transactions).race(() -> providers.update(view.id(), view.version(),
                draft(view.name(), Patch.of("other"), Patch.absent())), () -> storeAnswer(view));

        assertThat(cache.find(BarcodeFixtures.ANY)).isEmpty();
    }

    @Test // FM-BC-6: deleting waits for an answer that is just being stored, and takes it along
    void aServiceThatAnswersAtThisMoment_canBeDeleted() throws Exception {
        ProviderView view = create();

        HeldTransactions.readCommitted(transactions).race(() -> storeAnswer(view),
                () -> providers.delete(view.id(), view.version()));

        assertThat(rows.existsById(view.id())).isFalse();
        assertThat(cache.find(BarcodeFixtures.ANY)).isEmpty();
    }

    @Test // FM-BC-6: an answer that comes after the deletion is dropped
    void theAnswerOfADeletedService_isNotStored() throws Exception {
        ProviderView view = create();

        HeldTransactions.readCommitted(transactions).race(() -> providers.delete(view.id(), view.version()),
                () -> storeAnswer(view));

        assertThat(cache.find(BarcodeFixtures.ANY)).isEmpty();
    }
}
