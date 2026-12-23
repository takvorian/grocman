package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ActionRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.ProductTransitionRepository;
import de.tiktak.grocman.masterdata.persistence.StateRepository;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.RejectedChanges;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** What the database enforces for state transitions, and races between two transactions (FM-ST-1). */
@IntegrationTest
class TransitionRacesIT {

    private static final String H2 = "h2";

    @Autowired
    private ProductTransitionService transitions;

    @Autowired
    private ProductTransitionRepository repository;

    @Autowired
    private ProductService products;

    @Autowired
    private ProductRepository productRows;

    @Autowired
    private ActionService actions;

    @Autowired
    private ActionRepository actionRows;

    @Autowired
    private StateService states;

    @Autowired
    private StateRepository stateRows;

    @Autowired
    private UnitService units;

    @Autowired
    private PlatformTransactionManager transactions;

    private HeldTransactions held;
    private ProductView product;
    private ActionView action;
    private long cooked;
    private long soaked;

    @BeforeEach
    void setUp() {
        held = HeldTransactions.readCommitted(transactions);
        product = createProduct();
        action = actions.create(new ActionDraft(unique("Cook"), ActionIcon.COOK, null, true));
        cooked = states.create(new StateDraft(unique("cooked"), "#112233", true)).id();
        soaked = states.create(new StateDraft(unique("soaked"), "#112233", true)).id();
    }

    private static String unique(String prefix) {
        return prefix + " " + UUID.randomUUID();
    }

    private ProductView createProduct() {
        long gram = units.findShipped(ShippedUnit.GRAM).orElseThrow().id();
        return products.create(new ProductDraft(unique("Eggs"), null, ProductKind.FOOD, null, true,
                new ProductLinks(null, null, gram, null, null, null, null, null, null), ProductBehaviour.DEFAULT,
                new ProductAmounts(null, null, null),
                new ShelfLife(DueType.BEST_BEFORE, false, null, null, null, null, ChillMode.NONE, null), null,
                List.of()), false);
    }

    private TransitionDraft from(Long fromStateId) {
        return new TransitionDraft(action.id(), fromStateId, cooked, TransitionDueMode.KEEP, null, null,
                BigDecimal.ONE);
    }

    private List<TransitionView> transitionsOf(ProductView owner) {
        return transitions.list(new TransitionFilter(null, owner.id(), null, null), Pageable.ofSize(10)).getContent();
    }

    @Test // FM-ST-1: two transitions for the same product, action and from-state at once: the second one is refused
    void sameOriginAtTheSameTime_isKeptOnce() throws Exception {
        for (Long origin : new Long[] {null, soaked}) {
            held.race(() -> transitions.create(product.id(), from(origin)), () -> assertConflict(
                    () -> transitions.create(product.id(), from(origin)), ErrorCodes.TRANSITION_EXISTS));
        }
        assertThat(transitionsOf(product)).hasSize(2);
    }

    @Test // W09.3: copying to a product that gets the same transition meanwhile
    void copyRacingWithANewTransition_isRefused() throws Exception {
        ProductView other = createProduct();
        long source = transitions.create(product.id(), from(null)).id();

        held.race(() -> transitions.create(other.id(), from(null)), () -> assertConflict(
                () -> transitions.copy(source, List.of(other.id())), ErrorCodes.TRANSITION_EXISTS));
        assertThat(transitionsOf(other)).hasSize(1);
    }

    @Test // FM-ST-1, FM-P-8: a product deleted while it gets a transition
    void newTransition_racingWithTheProductDeletion_findsNoProduct() throws Exception {
        held.race(() -> products.delete(product.id(), product.version()),
                () -> assertThatThrownBy(() -> transitions.create(product.id(), from(null)))
                        .isInstanceOfSatisfying(ValidationException.class, refused -> assertThat(
                                refused.getViolations().getFirst().code()).isEqualTo(ErrorCodes.FIELD_UNKNOWN_ID)));
    }

    @Test // FM-ST-1: an action deleted while a transition chooses it, in both orders
    void actionDeletion_racingWithANewTransition() throws Exception {
        assumeFalse(H2.equals(System.getProperty(TestDatabaseInitializer.DATABASE_PROPERTY, H2)),
                "The foreign keys of H2 do not see uncommitted rows of other transactions");
        held.race(() -> transitions.create(product.id(), from(null)),
                () -> assertConflict(() -> actions.delete(action.id(), action.version()), ErrorCodes.ACTION_IN_USE));

        ActionView unused = actions.create(new ActionDraft(unique("Soak"), ActionIcon.SOAK, null, true));
        TransitionDraft draft = new TransitionDraft(unused.id(), null, cooked, TransitionDueMode.KEEP, null, null,
                BigDecimal.ONE);
        held.race(() -> actions.delete(unused.id(), unused.version()), () -> assertConflict(
                () -> transitions.create(product.id(), draft), ErrorCodes.CONCURRENT_MODIFICATION));
    }

    @Test // FM-ST-1: the database itself allows one transition per origin, also for "fresh" (an empty from-state)
    void schema_enforcesTheOrigin() {
        for (Long origin : new Long[] {null, soaked}) {
            transitions.create(product.id(), from(origin));
            RejectedChanges.assertViolates(() -> new TransactionTemplate(transactions).executeWithoutResult(status ->
                    repository.saveAndFlush(entity(origin))), ProductTransitionService.ORIGIN_CONSTRAINT);
        }
    }

    private ProductTransition entity(Long origin) {
        return new ProductTransition(productRows.findById(product.id()).orElseThrow(), from(origin),
                new TransitionReferences(actionRows.findById(action.id()).orElseThrow(),
                        origin == null ? null : stateRows.findById(origin).orElseThrow(),
                        stateRows.findById(cooked).orElseThrow(), null));
    }

    @Test // FM-ST-1: in a transaction with another isolation the check would read old data: it refuses to run
    void changesInAnotherIsolation_areRefused() {
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(
                status -> transitions.create(product.id(), from(null))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("FM-ST-1");
    }

    private static void assertConflict(Runnable change, String code) {
        assertThatThrownBy(change::run).isInstanceOfSatisfying(ConflictException.class,
                conflict -> assertThat(conflict.getCode()).isEqualTo(code));
    }
}
