package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Races of bulk changes of products with each other and with single saves (FM-P-7, W06.4). */
@IntegrationTest
class ProductBulkRacesIT {

    private static final NamedAmounts NOTHING_NAMED = new NamedAmounts(false, false);

    /** Every database writes it at the end of the statement. */
    private static final Pattern LOCKING = Pattern.compile("(?i)\\bfor (no key )?update\\b");

    @Autowired
    private ProductBulkService bulk;

    @Autowired
    private ProductService products;

    @Autowired
    private UnitService units;

    @Autowired
    private PlatformTransactionManager transactions;

    private HeldTransactions held;
    private ProductView first;
    private ProductView second;

    @BeforeEach
    void setUp() {
        held = HeldTransactions.readCommitted(transactions);
        first = products.create(draft(unique()), false);
        second = products.create(draft(unique()), false);
    }

    private static String unique() {
        return "Product " + UUID.randomUUID();
    }

    private ProductDraft draft(String name) {
        long gram = units.findShipped(ShippedUnit.GRAM).orElseThrow().id();
        return new ProductDraft(name, null, ProductKind.FOOD, null, true,
                new ProductLinks(null, null, gram, null, null, null, null, null, null), ProductBehaviour.DEFAULT,
                new ProductAmounts(null, null, null),
                new ShelfLife(DueType.BEST_BEFORE, false, null, null, null, null, ChillMode.NONE, null), null,
                List.of());
    }

    private static UnaryOperator<ProductDraft> renamed(String name) {
        return draft -> new ProductDraft(name, draft.description(), draft.kind(), draft.labelText(), draft.active(),
                draft.links(), draft.behaviour(), draft.amounts(), draft.shelfLife(), draft.nutrition(),
                draft.keyIds());
    }

    private static UnaryOperator<ProductDraft> below(ProductView parent) {
        return draft -> draft.withLinks(new ProductLinks(null, parent.id(), draft.links().stockUnitId(), null, null,
                null, null, null, null));
    }

    private static ProductChange rename(ProductView product, String name) {
        return new ProductChange(product.id(), product.version(), null, NOTHING_NAMED, renamed(name));
    }

    @Test // FM-P-7, W06.4: of two bulk changes of the same products, in whatever order, the second one is stale
    void twoBulkChanges_areNotMixed() throws Exception {
        String winner = unique();
        held.race(() -> bulk.change(List.of(rename(first, winner), rename(second, unique()))),
                () -> assertThatThrownBy(() -> bulk.change(List.of(rename(second, unique()),
                        rename(first, unique()))))
                        .isInstanceOfSatisfying(ConflictException.class, conflict -> {
                            assertThat(conflict.getCode()).isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION);
                            assertThat(conflict.getFieldViolations()).extracting(FieldViolation::field)
                                    .containsExactly("products[0].version", "products[1].version");
                        }));
        assertThat(products.get(first.id()).name()).isEqualTo(winner);
    }

    @Test // FM-P-7, W06.4: a bulk change against a single save, in both orders
    void bulkChangeAndSingleSave_areNotMixed() throws Exception {
        held.race(() -> products.update(first.id(), first.version(), draft(unique())),
                () -> assertStale(() -> bulk.change(List.of(rename(second, unique()), rename(first, unique())))));
        assertThat(products.get(second.id()).version()).isEqualTo(second.version());

        held.race(() -> bulk.change(List.of(rename(second, unique()))),
                () -> assertStale(() -> products.update(second.id(), second.version(), draft(unique()))));
    }

    @Test // FM-P-2: a bulk change and a single save that would build two levels together
    void parentsSetAtTheSameTime_keepOneLevel() throws Exception {
        ProductView third = products.create(draft(unique()), false);

        held.race(() -> products.update(second.id(), second.version(), below(third).apply(draft(second.name()))),
                () -> assertThatThrownBy(() -> bulk.change(List.of(
                        new ProductChange(first.id(), first.version(), second.id(), NOTHING_NAMED,
                                below(second)))))
                        .isInstanceOfSatisfying(ValidationException.class, refused -> assertThat(
                                refused.getViolations()).containsExactly(new FieldViolation(
                                        "products[0].parentProductId", ErrorCodes.FIELD_PARENT_IS_CHILD))));
    }

    @Test // W06.4: a name taken in the same moment is noticed by the database only: try again
    void nameTakenMeanwhile_isAConcurrentModification() throws Exception {
        String name = unique();
        held.race(() -> products.create(draft(name), false),
                () -> assertStale(() -> bulk.change(List.of(rename(first, name)))));
    }

    @Test // FM-P-7: in a transaction with another isolation the checks would read old data: it refuses to run
    void changesInAnotherIsolation_areRefused() {
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(
                status -> bulk.change(List.of(rename(first, unique())))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("FM-P-2");
    }

    private static void assertStale(Runnable change) {
        assertThatThrownBy(change::run).isInstanceOfSatisfying(ConflictException.class,
                conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION));
    }

    @Test // FM-P-7: the products are locked in the order of their ids, whatever the request says: no deadlock
    void products_areLockedInTheOrderOfTheirIds() {
        Logger statements = (Logger) LoggerFactory.getLogger("org.hibernate.SQL");
        Level usual = statements.getLevel();
        ListAppender<ILoggingEvent> log = new ListAppender<>();
        log.start();
        statements.addAppender(log);
        statements.setLevel(Level.DEBUG);
        try {
            bulk.change(List.of(rename(second, unique()), rename(first, unique())));
        } finally {
            statements.setLevel(usual);
            statements.detachAppender(log);
        }

        assertThat(log.list).extracting(ILoggingEvent::getFormattedMessage)
                .filteredOn(sql -> LOCKING.matcher(sql).find()).hasSize(1)
                .allSatisfy(sql -> assertThat(sql).containsPattern("order by \\w+\\.id\\s+for "));
    }
}
