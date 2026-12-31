package de.tiktak.grocman.masterdata.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Many barcodes saved together for an import (FM-P-4, FM-IMP-3): the rules of a single save, one by one. */
@IntegrationTest
@Import(TestRecordUses.class)
class BarcodeSyncIT {

    private static final long UNKNOWN = -1L;

    @Autowired
    private BarcodeSync sync;
    @Autowired
    private ProductService products;
    @Autowired
    private ProductBarcodeService barcodes;
    @Autowired
    private UnitService units;
    @Autowired
    private PlatformTransactionManager transactions;

    private List<BarcodeSync.Result> save(BarcodeSync.Entry... entries) {
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return Objects.requireNonNull(transaction.execute(status -> sync.save(List.of(entries))));
    }

    private StoredBarcode stored(long id) {
        return Objects.requireNonNull(new TransactionTemplate(transactions).execute(status -> sync.findAll().stream()
                .filter(barcode -> barcode.id() == id).findFirst().orElseThrow()));
    }

    private ProductView product() {
        return products.create(new ProductDraft("Product " + UUID.randomUUID(), null, ProductKind.FOOD, null, true,
                new ProductLinks(null, null, gram(), units.findShipped(ShippedUnit.PACKAGE).orElseThrow().id(), null,
                        null, null, null, null), ProductBehaviour.DEFAULT, new ProductAmounts(null, null, null),
                new ShelfLife(DueType.BEST_BEFORE, false, null, null, null, null, ChillMode.NONE, null), null,
                List.of()), false);
    }

    private long gram() {
        return units.findShipped(ShippedUnit.GRAM).orElseThrow().id();
    }

    private static String code() {
        return "T-" + UUID.randomUUID();
    }

    private static BarcodeDraft draft(String code, @Nullable String amount, @Nullable Long unitId,
            @Nullable Long storeId) {
        return new BarcodeDraft(code, amount == null ? null : new BigDecimal(amount), unitId, storeId,
                new BigDecimal("9.99"), null);
    }

    private static BarcodeDraft plain(String code) {
        return draft(code, null, null, null);
    }

    private StoredBarcode existing(ProductView product) {
        return stored(barcodes.create(product.id(), plain(code())).id());
    }

    private static List<String> refusals(BarcodeSync.Result result) {
        return result.refusals().stream().map(FieldViolation::field).toList();
    }

    @Test // FM-P-4, FM-IMP-3: what one entry breaks is its own; the others are saved, new ones without a price
    void refusedEntries_doNotStopTheOthers() {
        ProductView product = product();
        StoredBarcode kept = existing(product);
        String code = code();

        List<BarcodeSync.Result> results = save(
                new BarcodeSync.Entry(null, product.id(), draft("no/good", "1", null, UNKNOWN)),
                new BarcodeSync.Entry(kept, product.id(), draft(kept.draft().barcode(), "1", UNKNOWN, null)),
                new BarcodeSync.Entry(null, product.id(), draft(code, "500", gram(), null)),
                new BarcodeSync.Entry(null, product.id(), plain(code.toUpperCase())));

        assertThat(refusals(results.get(0))).containsExactly("barcode", "unitId", "storeId");
        assertThat(results.get(0).id()).isNull();
        assertThat(refusals(results.get(1))).containsExactly("unitId");
        assertThat(results.get(1).id()).isEqualTo(kept.id());
        assertThat(stored(kept.id())).isEqualTo(kept);
        assertThat(results.get(2).refusals()).isEmpty();
        assertThat(stored(results.get(2).id())).satisfies(saved -> {
            assertThat(saved.draft().barcode()).isEqualTo(code);
            assertThat(saved.draft().lastPrice()).isNull();
        });
        assertThat(results.get(3).refusals()).containsExactly(
                new FieldViolation("barcode", ErrorCodes.FIELD_BARCODE_NOT_UNIQUE));
    }

    @Test // FM-P-4: a refused entry keeps its code, which another one then cannot have
    void takenCodes_areRefusedInTurn() {
        ProductView product = product();
        StoredBarcode a = existing(product);
        StoredBarcode b = existing(product);
        StoredBarcode other = existing(product());

        List<BarcodeSync.Result> results = save(
                new BarcodeSync.Entry(b, product.id(), plain(a.draft().barcode())),
                new BarcodeSync.Entry(a, product.id(), plain(other.draft().barcode())));

        assertThat(results).allMatch(result -> refusals(result).equals(List.of("barcode")));
        assertThat(List.of(stored(a.id()), stored(b.id()))).containsExactly(a, b);
    }

    @Test // FM-P-4, FM-PR-5: codes change places; the price of a barcode stays
    void codes_changePlaces() {
        ProductView product = product();
        StoredBarcode a = existing(product);
        StoredBarcode b = existing(product());
        BigDecimal price = Objects.requireNonNull(a.draft().lastPrice());

        save(new BarcodeSync.Entry(a, product.id(), draft(b.draft().barcode(), "250", gram(), null)),
                new BarcodeSync.Entry(b, b.productId(), plain(a.draft().barcode())));

        assertThat(stored(a.id()).key()).isEqualTo(b.key());
        assertThat(stored(a.id()).draft().lastPrice()).isEqualByComparingTo(price);
        assertThat(stored(b.id()).key()).isEqualTo(a.key());
    }

    @Test // FM-P-4: whatever was changed or deleted since it was read stops the whole
    void changedMeanwhile_isAConflict() {
        ProductView product = product();
        StoredBarcode read = existing(product);
        barcodes.update(product.id(), read.id(), read.version(), plain(code()));
        StoredBarcode deleted = existing(product);
        barcodes.delete(product.id(), deleted.id(), deleted.version());

        requireConflict(new BarcodeSync.Entry(read, product.id(), plain(code())));
        requireConflict(new BarcodeSync.Entry(deleted, product.id(), plain(code())));
        requireConflict(new BarcodeSync.Entry(null, UNKNOWN, plain(code())));
    }

    private void requireConflict(BarcodeSync.Entry entry) {
        assertThatThrownBy(() -> save(entry)).isInstanceOfSatisfying(ConflictException.class,
                conflict -> assertThat(conflict.getCode()).isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION));
    }

    @Test // FM-P-4: a code another product gets at the same time
    void codeTakenAtTheSameTime_isAConflict() throws Exception {
        String code = code();
        ProductView first = product();
        ProductView second = product();

        HeldTransactions.readCommitted(transactions).race(() -> barcodes.create(first.id(), plain(code)),
                () -> requireConflict(new BarcodeSync.Entry(null, second.id(), plain(code))));

        assertThat(barcodes.findByCode(code).orElseThrow().product().id()).isEqualTo(first.id());
    }

    @Test // FM-IMP-3: only inside the transaction of the import
    void withoutATransaction_isRefused() {
        assertThatThrownBy(() -> sync.findAll()).isInstanceOf(IllegalTransactionStateException.class);
    }
}
