package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;

/** Races of the CSV import of products with single saves (W06.5, FM-P-7). */
@IntegrationTest
class ProductImportRacesIT {

    @Autowired
    private ProductImportService imports;

    @Autowired
    private ProductService products;

    @Autowired
    private UnitService units;

    @Autowired
    private PlatformTransactionManager transactions;

    private HeldTransactions held;

    @BeforeEach
    void setUp() {
        held = HeldTransactions.readCommitted(transactions);
    }

    private static String unique() {
        return "Product " + UUID.randomUUID();
    }

    private ProductDraft draft(String name) {
        long gram = units.findShipped(ShippedUnit.GRAM).orElseThrow().id();
        return new ProductDraft(name, null, ProductKind.FOOD, null, true,
                new ProductLinks(null, null, gram, null, null, null, null, null, null), ProductBehaviour.DEFAULT,
                new ProductAmounts(null, null, null), ShelfLife.DEFAULT, null, List.of());
    }

    private static byte[] file(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Test // W06.5: a product found by its name is renamed at the same time: the row does not mean it any more
    void productRenamedMeanwhile_isNotChanged() throws Exception {
        ProductView product = products.create(draft(unique()), false);

        held.race(() -> products.update(product.id(), product.version(), draft(unique())),
                () -> assertConflict(file("name,tareWeight\n" + product.name() + ",5"), "rows[0].name"));
    }

    @Test // W06.5: a product is deleted at the same time
    void productDeletedMeanwhile_isAConflict() throws Exception {
        ProductView product = products.create(draft(unique()), false);

        held.race(() -> products.delete(product.id(), product.version()),
                () -> assertConflict(file("id,tareWeight\n" + product.id() + ",5"), "rows[0].id"));
    }

    @Test // W06.5: the import starts from the product as it is after the wait and changes only its own columns
    void otherFieldsChangedMeanwhile_areKept() throws Exception {
        ProductView product = products.create(draft(unique()), false);
        ProductDraft inactive = new ProductDraft(product.name(), "meanwhile", ProductKind.FOOD, null, true,
                draft(product.name()).links(), ProductBehaviour.DEFAULT, new ProductAmounts(null, null, null),
                ShelfLife.DEFAULT, null, List.of());

        held.race(() -> products.update(product.id(), product.version(), inactive),
                () -> imports.importFile(file("id,tareWeight\n" + product.id() + ",5"), false));

        ProductView after = products.get(product.id());
        assertThat(after.description()).isEqualTo("meanwhile");
        assertThat(after.amounts().tareWeight()).isEqualByComparingTo("5");
    }

    private void assertConflict(byte[] file, String field) {
        assertThatThrownBy(() -> imports.importFile(file, false)).isInstanceOfSatisfying(ConflictException.class,
                conflict -> assertThat(conflict.getFieldViolations()).containsExactly(
                        new FieldViolation(field, ErrorCodes.CONCURRENT_MODIFICATION)));
    }
}
