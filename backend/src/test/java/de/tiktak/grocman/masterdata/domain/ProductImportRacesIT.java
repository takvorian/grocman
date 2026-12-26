package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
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

    private ProductDraft below(ProductView parent, String name) {
        ProductDraft draft = draft(name);
        return draft.withLinks(new ProductLinks(null, parent.id(), draft.links().stockUnitId(), null, null, null, null,
                null, null));
    }

    private static byte[] parentFile(ProductView child, String parent) {
        return file("id,parentProduct\n" + child.id() + "," + parent);
    }

    @Test // FM-P-2, W06.5: the parent an import chooses becomes a child at the same time: no second level
    void parentBecomingAChildMeanwhile_isRefused() throws Exception {
        ProductView top = products.create(draft(unique()), false);
        ProductView parent = products.create(draft(unique()), false);
        ProductView child = products.create(draft(unique()), false);

        held.race(() -> products.update(parent.id(), parent.version(), below(top, parent.name())),
                () -> assertInvalid(() -> imports.importFile(parentFile(child, parent.name()), false),
                        "rows[0].parentProduct", ErrorCodes.FIELD_PARENT_IS_CHILD));

        assertThat(products.get(child.id()).version()).isEqualTo(child.version());
    }

    @Test // FM-P-2, W06.5: the other way round, the single save finds the parent the import has made of the product
    void productBecomingAParentByTheImport_getsNoParent() throws Exception {
        ProductView top = products.create(draft(unique()), false);
        ProductView parent = products.create(draft(unique()), false);
        ProductView child = products.create(draft(unique()), false);

        held.race(() -> imports.importFile(parentFile(child, parent.name()), false),
                () -> assertInvalid(() -> products.update(parent.id(), parent.version(), below(top, parent.name())),
                        "parentProductId", ErrorCodes.FIELD_PRODUCT_HAS_CHILDREN));

        assertThat(products.get(parent.id()).version()).isEqualTo(parent.version());
    }

    @Test // W06.5: a parent found by its name is renamed at the same time: the file does not mean it any more
    void parentRenamedMeanwhile_isNotLinked() throws Exception {
        ProductView parent = products.create(draft(unique()), false);
        ProductView child = products.create(draft(unique()), false);

        held.race(() -> products.update(parent.id(), parent.version(), draft(unique())),
                () -> assertConflict(parentFile(child, parent.name()), "rows[0].parentProduct"));

        assertThat(products.get(child.id()).version()).isEqualTo(child.version());
    }

    @Test // W06.5: likewise a parent that is deleted at the same time
    void parentDeletedMeanwhile_isAConflict() throws Exception {
        ProductView parent = products.create(draft(unique()), false);
        ProductView child = products.create(draft(unique()), false);

        held.race(() -> products.delete(parent.id(), parent.version()),
                () -> assertConflict(parentFile(child, parent.name()), "rows[0].parentProduct"));
    }

    @Test // W06.5: also when the file has a row for the deleted parent: both rows are conflicts, so it is a 409
    void parentInTheFileDeletedMeanwhile_isAConflictOfBothRows() throws Exception {
        ProductView parent = products.create(draft(unique()), false);
        ProductView child = products.create(draft(unique()), false);
        String nameInFile = unique();

        held.race(() -> products.delete(parent.id(), parent.version()),
                () -> assertConflict(file("id,name,parentProduct\n" + parent.id() + "," + nameInFile + ",\n"
                        + child.id() + "," + child.name() + "," + nameInFile), "rows[0].id", "rows[1].parentProduct"));
    }

    @Test // W06.5: a parent the file names by its id, or gives its name itself, is meant whatever others call it
    void parentRenamedMeanwhile_isLinkedWhenTheFileStillMeansIt() throws Exception {
        ProductView byId = products.create(draft(unique()), false);
        ProductView namedInFile = products.create(draft(unique()), false);
        ProductView first = products.create(draft(unique()), false);
        ProductView second = products.create(draft(unique()), false);
        String nameInFile = unique();

        held.race(() -> {
            products.update(byId.id(), byId.version(), draft(unique()));
            products.update(namedInFile.id(), namedInFile.version(), draft(unique()));
        }, () -> imports.importFile(file("id,name,parentProduct\n"
                + first.id() + "," + first.name() + ",#" + byId.id() + "\n"
                + second.id() + "," + second.name() + "," + nameInFile + "\n"
                + namedInFile.id() + "," + nameInFile + ","), false));

        assertThat(products.get(first.id()).parentProduct().id()).isEqualTo(byId.id());
        assertThat(products.get(second.id()).parentProduct().id()).isEqualTo(namedInFile.id());
        assertThat(products.get(namedInFile.id()).name()).isEqualTo(nameInFile);
    }

    private static void assertInvalid(Runnable change, String field, String code) {
        assertThatThrownBy(change::run).isInstanceOfSatisfying(ValidationException.class,
                refused -> assertThat(refused.getViolations()).containsExactly(new FieldViolation(field, code)));
    }

    private void assertConflict(byte[] file, String... fields) {
        assertThatThrownBy(() -> imports.importFile(file, false)).isInstanceOfSatisfying(ConflictException.class,
                conflict -> assertThat(conflict.getFieldViolations()).containsExactly(
                        Stream.of(fields).map(field -> new FieldViolation(field, ErrorCodes.CONCURRENT_MODIFICATION))
                                .toArray(FieldViolation[]::new)));
    }
}
