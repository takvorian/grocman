package de.tiktak.grocman.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.ConversionDraft;
import de.tiktak.grocman.masterdata.domain.ConversionFilter;
import de.tiktak.grocman.masterdata.domain.ConversionScope;
import de.tiktak.grocman.masterdata.domain.ConversionView;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.LocationDraft;
import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.masterdata.domain.NutritionDraft;
import de.tiktak.grocman.masterdata.domain.NutritionValues;
import de.tiktak.grocman.masterdata.domain.ProductAmounts;
import de.tiktak.grocman.masterdata.domain.ProductBehaviour;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.ProductSync;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.StoredProduct;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.stock.persistence.IdempotencyRecordRepository;
import de.tiktak.grocman.stock.persistence.StockBookingRepository;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import de.tiktak.grocman.stock.persistence.StockTransactionRepository;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** The import of the products and their conversions from Grocy (FM-IMP-1, FM-IMP-3), and its labels (FM-QR-7). */
class GrocyImportProductsIT extends ImportTestBase {

    /** Numbers of {@link #basicUnits} in Grocy. */
    private static final long GRAM = 1;
    private static final long PACK = 2;
    private static final long PIECE = 3;
    private static final long KILO = 4;
    private static final int FEW = 5;
    private static final int MANY = 105;
    private static final String PARENT = "parent_product_id";

    @Autowired
    private StockBookingRepository stockBookings;
    @Autowired
    private StockEntryRepository stockEntries;
    @Autowired
    private StockTransactionRepository stockTransactions;
    @Autowired
    private IdempotencyRecordRepository answeredBookings;
    @Autowired
    private ImportedProductNumbers grocyNumbers;

    // --- What the tests look at --------------------------------------------------------------------------------------

    /** Four units GrocMan ships, so that nothing is asked. */
    private void basicUnits() {
        units("Gramm", "Packung", "Stück", "Kilogramm");
    }

    private StoredProduct product(String name) {
        return storedProducts().stream().filter(product -> product.draft().name().equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError(name));
    }

    private List<String> names() {
        return storedProducts().stream().map(product -> product.draft().name()).toList();
    }

    private @org.jspecify.annotations.Nullable String parentOf(String name) {
        Long parent = product(name).draft().links().parentProductId();
        return parent == null ? null : storedProducts().stream().filter(product -> product.id() == parent)
                .map(product -> product.draft().name()).findFirst().orElseThrow();
    }

    private List<ConversionView> productConversions() {
        return MasterRecords.all(page -> conversions.list(
                new ConversionFilter(null, ConversionScope.PRODUCT, null, null), page));
    }

    private List<String> conversionTexts() {
        return productConversions().stream().map(view -> view.product().name() + ": 1 " + view.fromUnit().name()
                + " = " + view.factor().stripTrailingZeros().toPlainString() + " " + view.toUnit().name()).toList();
    }

    private JsonNode update() throws Exception {
        return imported(ImportBehaviour.UPDATE, Map.of());
    }

    /** The messages of one code: the number of the record and its text. */
    private List<String> said(JsonNode run, String code) throws Exception {
        List<String> found = new ArrayList<>();
        for (JsonNode message : log(run.path("id").asLong(), "en")) {
            if (message.path("code").asString().equals(code)) {
                found.add(message.path("externalId").asString("-") + ": " + message.path("text").asString());
            }
        }
        return found;
    }

    private List<Object> everyProduct() {
        return List.of(storedProducts(), productConversions());
    }

    private void requireSecondImportChangesNothing() throws Exception {
        List<Object> before = everyProduct();
        long mapped = mappings.count();
        JsonNode again = update();
        assertThat(again.path("status").asString()).startsWith("COMPLETED");
        assertThat(counts(again, ImportEntity.PRODUCT)).matches("(\\d+) 0 0 \\d+ \\d+ 0");
        assertThat(counts(again, ImportEntity.PRODUCT_CONVERSION)).matches("(\\d+) 0 0 \\d+ \\d+ 0");
        assertThat(everyProduct()).isEqualTo(before);
        assertThat(mappings.count()).isEqualTo(mapped);
    }

    private StoredProduct change(String name, UnaryOperator<ProductDraft> change) {
        StoredProduct product = product(name);
        ProductDraft draft = change.apply(product.draft());
        productService.update(product.id(), product.version(), draft);
        return product(draft.name());
    }

    private long create(String name, String unit) {
        ProductLinks links = new ProductLinks(null, null, unit(unit).id(), null, null, null, null, null, null);
        return productService.create(new ProductDraft(name, "mine", ProductKind.FOOD, null, true, links,
                ProductBehaviour.DEFAULT, new ProductAmounts(null, null, null), new ShelfLife(DueType.BEST_BEFORE,
                        false, null, null, null, null, ChillMode.NONE, null), null, List.of()), false).id();
    }

    private static ProductDraft withLinks(ProductDraft draft, ProductLinks links) {
        return new ProductDraft(draft.name(), draft.description(), draft.kind(), draft.labelText(), draft.active(),
                links, draft.behaviour(), draft.amounts(), draft.shelfLife(), draft.nutrition(), draft.keyIds());
    }

    private static ProductDraft withParent(ProductDraft draft, long parentId) {
        ProductLinks links = draft.links();
        return withLinks(draft, new ProductLinks(links.productGroupId(), parentId, links.stockUnitId(),
                links.purchaseUnitId(), links.consumeUnitId(), links.defaultContainerTypeId(),
                links.defaultLocationId(), links.consumeLocationId(), links.defaultStoreId()));
    }

    private static ProductDraft withNutrition(ProductDraft draft, NutritionDraft nutrition) {
        return new ProductDraft(draft.name(), draft.description(), draft.kind(), draft.labelText(), draft.active(),
                draft.links(), draft.behaviour(), draft.amounts(), draft.shelfLife(), nutrition, draft.keyIds());
    }

    private static void requireAmount(BigDecimal amount, String expected) {
        assertThat(amount).isEqualByComparingTo(expected);
    }

    // --- The recorded household -------------------------------------------------------------------------------------

    private Map<String, String> householdAnswers() throws Exception {
        Map<String, String> answers = proposals();
        answers.put("PRODUCT_CONVERSION:9:CONVERSION_OF_ONE", "TAKE");
        return answers;
    }

    @Test // FM-IMP-1, FM-IMP-3: the preview of the household counts, asks and changes nothing
    void preview_ofTheHousehold() throws Exception {
        JsonNode preview = preview(ImportBehaviour.UPDATE);

        assertThat(preview.path("stages")).hasSize(2);
        assertThat(preview.path("stages").get(1).path("stage").asString()).isEqualTo("PRODUCTS");
        assertThat(counts(preview, ImportEntity.PRODUCT)).isEqualTo("34 34 0 0 0 0");
        assertThat(counts(preview, ImportEntity.PRODUCT_CONVERSION)).isEqualTo("11 9 0 0 2 0"); // 2 are 1:1
        JsonNode question = question(preview, "PRODUCT_CONVERSION:9:CONVERSION_OF_ONE");
        assertThat(question.path("recordName").asString()).isEqualTo("Milch: Packung \u2192 Liter");
        assertThat(question.path("proposal").asString()).isEqualTo("LEAVE_OUT");
        assertThat(question.path("required").asBoolean()).isTrue();
        assertThat(codesOf(preview.path("hints"))).filteredOn("OPENED_COUNTS_AS_MISSING"::equals).hasSize(1);
        // without the conversion of one, a pack of milk leads nowhere
        assertThat(preview.path("hints").valueStream()
                .filter(hint -> hint.path("code").asString().equals("NO_WAY_FROM_PURCHASE_UNIT"))
                .map(hint -> hint.path("recordName").asString())).containsExactly("Milch");
        assertThat(everyProduct()).isEqualTo(List.of(List.of(), List.of()));
        assertThat(mappings.count()).isZero();
    }

    @Test // FM-IMP-1, FM-IMP-3, FM-P-2, FM-NU-2, D35: the household twice, without duplicates or changes
    void household_importedTwice() throws Exception {
        JsonNode first = imported(ImportBehaviour.UPDATE, householdAnswers());

        assertThat(first.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(counts(first, ImportEntity.PRODUCT)).isEqualTo("34 34 0 0 0 0");
        assertThat(counts(first, ImportEntity.PRODUCT_CONVERSION)).isEqualTo("11 10 0 0 1 0");
        assertThat(names()).hasSize(34);
        requireHousehold();
        assertThat(conversionTexts()).containsExactlyInAnyOrder("Weizenmehl: 1 Packung = 1000 Gramm",
                "Milch: 1 Packung = 1 Liter", "Hackfleisch: 1 Packung = 500 Gramm",
                "Gouda in Scheiben: 1 Slice = 25 Gramm", "Apfelsaft: 1 Kasten = 6 Flasche",
                "Apfelsaft: 1 Flasche = 0.75 Liter", "Eier: 1 Packung = 6 Stück", "Butter: 1 Packung = 250 Gramm",
                "Zwiebeln \"rot\": 1 Netz = 1000 Gramm", "Rote Linsen: 1 Beutel = 500 Gramm");
        assertThat(said(first, "PARENT_FLATTENED")).singleElement().asString().startsWith("33: ").contains("Nüsse");
        assertThat(said(first, "REFERENCE_MISSING")).singleElement().asString()
                .isEqualTo("24: Product group stays empty: No. 10 no longer exists in Grocy or was left out.");
        assertThat(said(first, "NEVER_EXPIRES_NOT_POSSIBLE")).singleElement().asString().startsWith("36: ");
        assertThat(said(first, "DAYS_NEVER_NOT_POSSIBLE")).singleElement().asString().startsWith("14: ");
        assertThat(said(first, "OPENED_COUNTS_AS_MISSING")).singleElement().asString().endsWith(": 33.");
        assertThat(said(first, "FIELD_DROPPED")).hasSize(9);
        assertThat(mappings.count()).isEqualTo(14 + 3 + 6 + 5 + 9 + 34 + 10);

        List<Object> before = everyProduct();
        assertThat(preview(ImportBehaviour.UPDATE).path("questions").valueStream()
                .map(question -> question.path("key").asString()))
                .containsExactly("PRODUCT_CONVERSION:17:CONVERSION_OF_ONE"); // left out, so it is asked again
        requireSecondImportChangesNothing();
        assertThat(everyProduct()).isEqualTo(before);
        JsonNode skipped = imported(ImportBehaviour.SKIP, Map.of());
        assertThat(counts(skipped, ImportEntity.PRODUCT)).isEqualTo("34 0 0 0 34 0");
        assertThat(counts(skipped, ImportEntity.PRODUCT_CONVERSION)).isEqualTo("11 0 0 0 11 0");
        assertThat(everyProduct()).isEqualTo(before);
    }

    private void requireHousehold() {
        ProductDraft tomatoes = product("Tomaten, gehackt").draft();
        assertThat(tomatoes.kind()).isEqualTo(ProductKind.FOOD);
        assertThat(tomatoes.links()).isEqualTo(new ProductLinks(allGroups().stream()
                .filter(group -> group.name().equals("Konserven")).findFirst().orElseThrow().id(), null,
                unit("Dose").id(), unit("Dose").id(), unit("Dose").id(), null, location("Vorratskammer").id(),
                location("Kühlschrank").id(), allStores().stream()
                        .filter(store -> store.name().equals("Supermarkt am Beispielplatz")).findFirst().orElseThrow()
                        .id()));
        assertThat(tomatoes.behaviour()).isEqualTo(new ProductBehaviour(true, true, true, true, true));
        requireAmount(tomatoes.amounts().minStockAmount(), "4");
        requireAmount(tomatoes.amounts().quickConsumeAmount(), "1");
        assertThat(tomatoes.amounts().tareWeight()).isNull();
        assertThat(tomatoes.shelfLife()).isEqualTo(new ShelfLife(DueType.BEST_BEFORE, false, 365, 3, null, null,
                ChillMode.NONE, null));
        assertThat(tomatoes.nutrition()).satisfies(nutrition -> {
            requireAmount(nutrition.refAmount(), "1");
            assertThat(nutrition.refUnitId()).isEqualTo(unit("Dose").id());
            requireAmount(nutrition.values().energyKcal(), "95");
            assertThat(nutrition.values().withEnergy(null)).isEqualTo(NutritionValues.UNKNOWN);
        });
        assertThat(product("Hackfleisch").draft().shelfLife().dueType()).isEqualTo(DueType.USE_BY);
        ProductDraft salt = product("Salz").draft();
        assertThat(salt.shelfLife().neverExpires()).isTrue();
        assertThat(salt.behaviour().stockTracked()).isTrue();
        assertThat(salt.behaviour().checkStockInRecipes()).isFalse();
        requireAmount(salt.nutrition().values().energyKcal(), "0");
        requireAmount(product("Reis im Vorratsglas").draft().amounts().tareWeight(), "450.5");
        assertThat(product("Reis im Vorratsglas").draft().nutrition()).isNull();
        assertThat(product("Kopfsalat").draft().behaviour().freezable()).isFalse();
        assertThat(product("Pfefferminztee").draft().description())
                .isEqualTo("Zieht 8 Minuten.\nRand & Etikett aufheben");
        assertThat(product("Instantsuppe").draft().active()).isFalse();
        assertThat(product("Butter").draft().links().consumeUnitId()).isEqualTo(unit("Packung").id());
        assertThat(product("Ahornsirup").draft().shelfLife()).isEqualTo(new ShelfLife(DueType.BEST_BEFORE, false,
                null, 60, null, null, ChillMode.NONE, null));
        assertThat(product("Joghurt").draft().behaviour().stockTracked()).isTrue(); // no_own_stock says less
        assertThat(List.of(parentOf("Naturjoghurt"), parentOf("Erdbeerjoghurt"), parentOf("Gouda in Scheiben"),
                parentOf("Haselnüsse"), parentOf("Haselnüsse, gemahlen"), parentOf("Rote Linsen")))
                .containsExactly("Joghurt", "Joghurt", "Käse", "Nüsse", "Nüsse", "Linsen");
    }

    // --- Which product is which (FM-IMP-1) --------------------------------------------------------------------------

    @Test // FM-IMP-1: a product the import did not create is only mapped, at every run, with its conversions
    void productOfGrocMan_isNeverChanged() throws Exception {
        basicUnits();
        create("mehl", "Kilogramm");
        create("Reis", "Gramm");
        grocy.product(1, "Mehl", GRAM).put("description", "other").put("calories", 3);
        grocy.product(2, "Reis", GRAM).put("qu_id_purchase", PACK);
        productConversion(11, 1, PACK, GRAM, "1000");
        List<Object> before = everyProduct();

        JsonNode preview = preview(ImportBehaviour.UPDATE);
        assertThat(preview.path("hints").valueStream()
                .filter(hint -> hint.path("entity").asString("").equals("PRODUCT"))
                .map(hint -> hint.path("code").asString() + hint.path("arguments"))).contains("RECOGNISED_COUNT[\"2\"]")
                .noneMatch(hint -> hint.startsWith("RECOGNISED[") || hint.startsWith("RECOGNISED_OTHER"));
        JsonNode run = update();

        assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("2 0 0 2 0 0");
        assertThat(counts(run, ImportEntity.PRODUCT_CONVERSION)).isEqualTo("1 0 0 1 0 0");
        assertThat(said(run, "RECOGNISED_OTHER_UNIT")).containsExactly("1: GrocMan already had \"mehl\"; "
                + "it stays as it is. Its stock unit is Kilogramm, in Grocy it is Gramm.");
        assertThat(said(run, "RECOGNISED")).contains("2: GrocMan already had \"Reis\"; it stays as it is.");
        assertThat(everyProduct()).isEqualTo(before);
        assertThat(mappingOf(ImportEntity.PRODUCT, 1).isRecordCreated()).isFalse();
        grocy.row(PRODUCTS, 1).put("name", "Dinkelmehl").put("active", 0); // the mapping does not follow names
        grocy.product(3, "Mehl", GRAM);
        assertThat(counts(update(), ImportEntity.PRODUCT)).isEqualTo("3 1 0 2 0 0");
        assertThat(names()).containsExactly("mehl", "Reis", "Mehl (2)");
        assertThat(counts(imported(ImportBehaviour.SKIP, Map.of()), ImportEntity.PRODUCT)).isEqualTo("3 0 0 2 1 0");
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-1: equal names: the lowest number keeps the name, the others are numbered, and stay so
    void equalNames_areNumbered() throws Exception {
        basicUnits();
        create("Tee", "Gramm");
        String longName = "x".repeat(100);
        grocy.product(1, "Tee (2)", GRAM);
        grocy.product(2, "Milch", GRAM);
        grocy.product(3, "milch", GRAM);
        grocy.product(4, "MILCH", GRAM);
        grocy.product(5, longName, GRAM);
        grocy.product(6, longName, GRAM);
        grocy.product(7, "Tee", GRAM);
        grocy.product(8, "Tee", GRAM);

        JsonNode run = update();

        assertThat(names()).containsExactly("Tee", "Tee (2)", "Milch", "milch (2)", "MILCH (3)", longName,
                "x".repeat(96) + " (2)", "Tee (3)");
        assertThat(said(run, "NAME_NUMBERED")).containsExactly(
                "3: \"Milch\" (No. 2 in Grocy) has the same name for GrocMan; this product is called \"milch (2)\".",
                "4: \"Milch\" (No. 2 in Grocy) has the same name for GrocMan; this product is called \"MILCH (3)\".",
                "6: \"" + longName + "\" (No. 5 in Grocy) has the same name for GrocMan; this product is called \""
                        + "x".repeat(96) + " (2)\".");
        assertThat(said(run, "NAME_NUMBERED_BESIDE_OTHER")).containsExactly("8: Another product of GrocMan already "
                + "has the name \"Tee\"; this one is called \"Tee (3)\".");
        requireSecondImportChangesNothing();
        grocy.row(PRODUCTS, 3).put("name", "Hafermilch"); // the number 2 is free: nobody moves up
        update();
        assertThat(names()).contains("Hafermilch", "MILCH (3)").doesNotContain("milch (2)");
        grocy.row(PRODUCTS, 2).put("name", "Kuhmilch"); // the name itself is free
        update();
        assertThat(names()).contains("Kuhmilch", "MILCH");
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-1: names passed on among imported products, in one run
    void renamedProducts_passTheirNamesOn() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        grocy.product(2, "B", GRAM);
        update();
        long first = product("A").id();
        grocy.row(PRODUCTS, 1).put("name", "B");
        grocy.row(PRODUCTS, 2).put("name", "A");

        assertThat(counts(update(), ImportEntity.PRODUCT)).isEqualTo("2 0 2 0 0 0");

        assertThat(product("B").id()).isEqualTo(first);
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-1, Q-SEC-9: what GrocMan cannot call by its name is left out, and so is what repeats the key
    void unusableNames_areLeftOut() throws Exception {
        basicUnits();
        grocy.product(1, "x".repeat(101), GRAM);
        grocy.product(2, "a\u0007b", GRAM);
        grocy.product(3, "  ", GRAM);
        grocy.product(4, "Key", GRAM).put("description", "<p>" + FakeGrocy.KEY.replace("K", "&#75;") + "</p>");
        grocy.product(5, "Good", GRAM).put(PARENT, 1);
        grocy.product(6, "Split", GRAM).put("description", "<p>" + FakeGrocy.KEY.substring(0, 5) + "<b></b>"
                + FakeGrocy.KEY.substring(5) + "</p>"); // no text of the row holds it, the plain one does

        JsonNode run = update();

        assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("6 1 0 0 5 0");
        assertThat(names()).containsExactly("Good");
        assertThat(said(run, "KEY_IN_TEXT")).hasSize(2);
        assertThat(codes(run)).contains("NAME_TOO_LONG", "NAME_NOT_USABLE", "KEY_IN_TEXT", "PARENT_MISSING");
    }

    @Test // FM-IMP-1: deleted in GrocMan: created again; gone in Grocy: it stays and is counted
    void deletedProducts() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        grocy.product(2, "B", GRAM);
        productConversion(11, 1, PACK, GRAM, "10");
        update();
        StoredProduct deleted = product("A");
        productService.delete(deleted.id(), deleted.version());
        create("A", "Gramm"); // made again by hand: not the import's
        grocy.remove(PRODUCTS, 2);

        JsonNode run = update();

        assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("1 0 0 1 0 0");
        assertThat(mappingOf(ImportEntity.PRODUCT, 1)).satisfies(mapping -> {
            assertThat(mapping.getInternalId()).isEqualTo(product("A").id());
            assertThat(mapping.isRecordCreated()).isFalse();
        });
        assertThat(said(run, "GONE_IN_SOURCE")).singleElement().asString().contains(": 1.");
        assertThat(names()).containsExactly("B", "A");
        assertThat(preview(ImportBehaviour.UPDATE).path("hints").valueStream()
                .map(hint -> hint.path("code").asString())).contains("GONE_IN_SOURCE");

        StoredProduct byHand = product("A");
        productService.delete(byHand.id(), byHand.version());
        assertThat(counts(update(), ImportEntity.PRODUCT)).isEqualTo("1 1 0 0 0 0");
        assertThat(mappingOf(ImportEntity.PRODUCT, 1).isRecordCreated()).isTrue();
        assertThat(conversionTexts()).containsExactly("A: 1 Packung = 10 Gramm");
    }

    @Test // FM-IMP-1: UPDATE takes over what Grocy knows and keeps what it does not; SKIP touches nothing
    void update_keepsWhatGrocyDoesNotKnow() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM).put("description", "<p>of Grocy</p>").put("min_stock_amount", 5)
                .put("calories", 2);
        update();
        StoredProduct changed = change("A", draft -> new ProductDraft("Mine", "mine", ProductKind.DISH, "label",
                false, draft.links(), new ProductBehaviour(true, false, false, true, true),
                new ProductAmounts(BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN), new ShelfLife(DueType.USE_BY,
                        false, 9, 9, 9, 9, ChillMode.DAYS_AFTER_PURCHASE, 2),
                new NutritionDraft(BigDecimal.ONE, unit("Gramm").id(), new NutritionValues(BigDecimal.TEN,
                        BigDecimal.ONE, null, null, null, null, null, null)), List.of()));
        assertThat(imported(ImportBehaviour.SKIP, Map.of()).path("status").asString()).startsWith("COMPLETED");
        assertThat(product("Mine")).isEqualTo(changed);

        assertThat(counts(update(), ImportEntity.PRODUCT)).isEqualTo("1 0 1 0 0 0");

        ProductDraft draft = product("A").draft();
        assertThat(draft.description()).isEqualTo("of Grocy");
        assertThat(draft.active()).isTrue();
        assertThat(draft.behaviour()).isEqualTo(new ProductBehaviour(true, true, true, false, false));
        requireAmount(draft.amounts().minStockAmount(), "5");
        requireAmount(draft.amounts().quickConsumeAmount(), "1");
        assertThat(draft.amounts().tareWeight()).isNull();
        assertThat(draft.kind()).isEqualTo(ProductKind.DISH);
        assertThat(draft.labelText()).isEqualTo("label");
        assertThat(draft.shelfLife()).isEqualTo(new ShelfLife(DueType.BEST_BEFORE, false, null, null, null, null,
                ChillMode.DAYS_AFTER_PURCHASE, 2));
        requireAmount(draft.nutrition().values().energyKcal(), "2");
        requireAmount(draft.nutrition().values().fat(), "1");
        grocy.row(PRODUCTS, 1).putNull("calories").putNull("description"); // emptied in Grocy
        assertThat(counts(update(), ImportEntity.PRODUCT)).isEqualTo("1 0 1 0 0 0");
        draft = product("A").draft();
        assertThat(draft.description()).isNull();
        assertThat(draft.nutrition().values().energyKcal()).isNull();
        requireAmount(draft.nutrition().values().fat(), "1"); // Grocy knows no fat
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-3: what is empty in Grocy, also only once it is plain text, becomes empty in GrocMan
    void emptiedValues_becomeEmpty() throws Exception {
        basicUnits();
        for (long id = 1; id <= 3; id++) {
            grocy.product(id, "P" + id, GRAM).put("description", "<p>text</p>").put("calories", 3)
                    .put("min_stock_amount", 5).put("quick_consume_amount", 2).put("default_best_before_days", 7)
                    .put("qu_id_purchase", PACK).put("enable_tare_weight_handling", 1).put("tare_weight", 9);
        }
        productConversion(11, 3, PACK, GRAM, "2");
        update();
        grocy.row(PRODUCTS, 1).put("description", "").putNull("calories").putNull("min_stock_amount")
                .putNull("quick_consume_amount").putNull("default_best_before_days").putNull("qu_id_purchase")
                .putNull("tare_weight");
        grocy.row(PRODUCTS, 2).put("description", "<p><br>&nbsp;</p>").put("calories", " ");
        grocy.row(PRODUCTS, 3).putNull("description");

        assertThat(counts(update(), ImportEntity.PRODUCT)).isEqualTo("3 0 3 0 0 0");

        ProductDraft emptied = product("P1").draft();
        assertThat(emptied.nutrition()).isNull();
        assertThat(emptied.links().purchaseUnitId()).isNull();
        assertThat(emptied.shelfLife().defaultDueDays()).isNull();
        requireAmounts(1, "-", "-", "-");
        assertThat(product("P2").draft().nutrition()).isNull();
        requireAmount(product("P3").draft().nutrition().values().energyKcal(), "3");
        assertThat(storedProducts()).allMatch(product -> product.draft().description() == null);
        requireSecondImportChangesNothing();
    }

    @Test // FM-NU-2: whichever comes first, another stock unit or the energy; a table for 100 g is the user's
    void energy_doesNotDependOnTheOrderOfChanges() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM).put("calories", 3);
        grocy.product(2, "B", GRAM).put("calories", 3);
        update();
        NutritionDraft per100 = new NutritionDraft(new BigDecimal("100"), unit("Gramm").id(),
                NutritionValues.UNKNOWN.withEnergy(new BigDecimal("155")));
        change("B", draft -> withNutrition(draft, per100));

        for (long id = 1; id <= 2; id++) {
            grocy.row(PRODUCTS, id).put("qu_id_stock", PIECE).putNull("calories");
        }
        JsonNode run = update();
        assertThat(product("A").draft().nutrition()).isNull();
        requireAmount(product("B").draft().nutrition().values().energyKcal(), "155");
        assertThat(codes(run)).doesNotContain("NUTRITION_KEPT");

        grocy.row(PRODUCTS, 1).put("calories", 70);
        assertThat(codes(update())).doesNotContain("NUTRITION_KEPT");
        requireAmount(product("A").draft().nutrition().values().energyKcal(), "70");
        assertThat(product("A").draft().nutrition().refUnitId()).isEqualTo(unit("Stück").id());

        grocy.row(PRODUCTS, 1).put("qu_id_stock", PACK).put("calories", "?"); // not readable: the old one stays
        assertThat(codes(update())).contains("VALUE_NOT_READABLE");
        assertThat(product("A").draft().nutrition().refUnitId()).isEqualTo(unit("Stück").id());
        grocy.row(PRODUCTS, 1).put("calories", 400);
        assertThat(codes(update())).doesNotContain("NUTRITION_KEPT");
        requireAmount(product("A").draft().nutrition().values().energyKcal(), "400");
        assertThat(product("A").draft().nutrition().refUnitId()).isEqualTo(unit("Packung").id());
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-3: a number written as a text is one; what is none is named and leaves what GrocMan has
    void numbersWrittenAsTexts() throws Exception {
        basicUnits();
        grocy.product(1, "top", GRAM);
        grocy.product(2, "A", GRAM).put("min_stock_amount", "5").put("quick_consume_amount", " 1.5 ")
                .put("calories", "2.5").put("default_best_before_days", "7").put("due_type", "2").put(PARENT, "1")
                .put("qu_id_purchase", "2").put("qu_id_stock", "1").put("active", "1").put("move_on_open", "1")
                .put("should_not_be_frozen", "0").put("enable_tare_weight_handling", "1").put("tare_weight", "4e1");
        grocy.add(CONVERSIONS, 11, "{\"from_qu_id\":\"2\",\"to_qu_id\":\"1\",\"factor\":\"2.5\","
                + "\"product_id\":\"2\"}");
        grocy.add(CONVERSIONS, 12, "{\"from_qu_id\":2,\"to_qu_id\":3,\"factor\":8,\"product_id\":\"\"}");

        JsonNode run = update();

        assertThat(codes(run)).doesNotContain("VALUE_NOT_READABLE");
        ProductDraft draft = product("A").draft();
        requireAmounts(2, product("A"), "5", "1.5", "40");
        requireAmount(draft.nutrition().values().energyKcal(), "2.5");
        assertThat(draft.shelfLife()).isEqualTo(new ShelfLife(DueType.USE_BY, false, 7, null, null, null,
                ChillMode.NONE, null));
        assertThat(draft.behaviour()).isEqualTo(new ProductBehaviour(true, true, true, false, true));
        assertThat(draft.active()).isTrue();
        assertThat(draft.links().purchaseUnitId()).isEqualTo(unit("Packung").id());
        assertThat(parentOf("A")).isEqualTo("top");
        assertThat(conversionTexts()).containsExactly("A: 1 Packung = 2.5 Gramm");
        assertThat(factors("Packung", "Stück")).hasSize(1);

        List<String> columns = List.of("active", "parent_product_id", "default_best_before_days", "due_type",
                "qu_id_purchase", "should_not_be_frozen", "move_on_open", "min_stock_amount", "quick_consume_amount",
                "enable_tare_weight_handling", "tare_weight", "calories", "quick_open_amount");
        columns.forEach(column -> grocy.row(PRODUCTS, 2).put(column, "abc"));
        List<Object> before = everyProduct();
        run = update();
        assertThat(everyProduct()).isEqualTo(before);
        assertThat(said(run, "VALUE_NOT_READABLE")).hasSize(columns.size()).contains("2: \"min_stock_amount\" is "
                + "not taken over: Grocy has \"abc\" there, which GrocMan cannot read.");
        assertThat(preview(ImportBehaviour.UPDATE).path("hints").toString()).contains("VALUE_NOT_READABLE");

        grocy.row(PRODUCTS, 2).put("enable_tare_weight_handling", 1); // the tare itself is not readable
        update();
        requireAmounts(2, product("A"), "5", "1.5", "40");
        grocy.row(PRODUCTS, 2).put("qu_id_stock", KILO); // 5 g are not 5 kg
        update();
        requireAmounts(2, product("A"), "-", "-", "40");
    }

    @Test // FM-IMP-3, D35: the same for a product that never expires and for amounts that do not fit
    void unusableValues_leaveWhatIsThere() throws Exception {
        basicUnits();
        amounts(1, "5", "2", 1, "3");
        grocy.row(PRODUCTS, 1).put("default_best_before_days", -1).put("calories", 4);
        update();
        List<Object> before = everyProduct();
        amounts(2, "-1", "0.00001", 1, "-3");
        ObjectNode unusable = grocy.row(PRODUCTS, 2);
        grocy.remove(PRODUCTS, 1);
        grocy.remove(PRODUCTS, 2);
        grocy.product(1, "P1", GRAM).setAll(unusable.put("id", 1).put("name", "P1").put("calories", -5)
                .put("default_best_before_days", "never").put("location_id", "x"));

        JsonNode run = update();

        assertThat(everyProduct()).isEqualTo(before);
        assertThat(said(run, "VALUE_NOT_USABLE")).hasSize(4);
        assertThat(said(run, "VALUE_NOT_READABLE")).hasSize(2);
        grocy.row(PRODUCTS, 1).put("default_best_before_days", 9);
        update();
        assertThat(product("P1").draft().shelfLife().defaultDueDays()).isEqualTo(9);
        grocy.row(PRODUCTS, 1).put("default_best_before_days", -2);
        update();
        assertThat(product("P1").draft().shelfLife().defaultDueDays()).isEqualTo(9);
    }

    @Test // FM-IMP-3: the columns the other tables share with the products
    void unreadableFlags_ofBasicMasterData() throws Exception {
        basicUnits();
        grocy.add(LOCATIONS, 1, "{\"name\":\"L\",\"active\":\"0\",\"is_freezer\":\"1\"}");
        update();
        assertThat(location("L").active()).isFalse();
        assertThat(location("L").type()).isEqualTo(LocationType.FREEZER);
        grocy.row(LOCATIONS, 1).put("active", "no").put("is_freezer", "no");

        JsonNode run = update();

        assertThat(said(run, "VALUE_NOT_READABLE")).hasSize(2);
        assertThat(location("L").active()).isFalse();
        assertThat(location("L").type()).isEqualTo(LocationType.FREEZER);
    }

    @Test // FM-IMP-3: an inactive unit whose switch cannot be read stays inactive
    void unreadableSwitch_ofAUnit() throws Exception {
        basicUnits();
        grocy.row(UNITS, PACK).put("active", 0);
        grocy.add(UNITS, 5, "{\"name\":\"Tube\",\"name_plural\":\"Tuben\",\"active\":0}");
        imported(ImportBehaviour.UPDATE, proposals());
        assertThat(unit("Tube").active()).isFalse();
        grocy.row(UNITS, 5).put("active", "no");

        assertThat(said(update(), "VALUE_NOT_READABLE")).hasSize(1);

        assertThat(unit("Tube").active()).isFalse();
    }

    private List<String> descriptions() {
        List<String> descriptions = new ArrayList<>();
        descriptions.add(unit("Tube").description());
        descriptions.add(location("L").description());
        descriptions.add(allGroups().getFirst().description());
        descriptions.add(allStores().getFirst().description());
        return descriptions;
    }

    @Test // FM-IMP-3: a description emptied in Grocy becomes empty in basic master data too, an unreadable one stays
    void emptiedDescriptions_ofBasicMasterData() throws Exception {
        basicUnits();
        Map<String, Long> rows = Map.of(UNITS, 5L, LOCATIONS, 1L, GROUPS, 1L, STORES, 1L);
        for (Map.Entry<String, Long> row : rows.entrySet()) {
            grocy.add(row.getKey(), row.getValue(), "{\"name\":\"" + (row.getValue() == 5 ? "Tube" : "L")
                    + "\",\"name_plural\":\"Tuben\",\"active\":1,\"is_freezer\":1,\"description\":\"text\"}");
        }
        imported(ImportBehaviour.UPDATE, proposals());
        assertThat(descriptions()).containsOnly("text").hasSize(4);
        rows.forEach((table, id) -> grocy.row(table, id).putArray("description").add(1));

        JsonNode run = update();

        assertThat(descriptions()).containsOnly("text");
        assertThat(said(run, "VALUE_NOT_READABLE")).hasSize(4);
        rows.forEach((table, id) -> grocy.row(table, id).put("description", " "));
        imported(ImportBehaviour.SKIP, Map.of());
        assertThat(descriptions()).containsOnly("text");
        update();
        assertThat(descriptions()).containsOnlyNulls().hasSize(4);
        requireSecondImportChangesNothing();
    }

    // --- Fields (FM-IMP-3) ------------------------------------------------------------------------------------------

    @Test // FM-IMP-3: records that are gone or inactive cost the reference, not the product
    void references_missingOrInactive() throws Exception {
        basicUnits();
        grocy.add(LOCATIONS, 1, "{\"name\":\"Shed\",\"active\":0,\"is_freezer\":0}");
        grocy.add(STORES, 1, "{\"name\":\"Shop\",\"active\":1}");
        grocy.product(1, "A", GRAM).put("location_id", 1).put("default_consume_location_id", 9)
                .put("shopping_location_id", 1).put("qu_id_purchase", 77).put("qu_id_consume", 78)
                .put("product_group_id", 5);

        JsonNode run = update();

        assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("1 1 0 0 0 0");
        assertThat(said(run, "REFERENCE_INACTIVE"))
                .containsExactly("1: Default location stays empty: \"Shed\" is inactive.");
        assertThat(said(run, "REFERENCE_MISSING")).hasSize(4);
        assertThat(product("A").draft().links()).isEqualTo(new ProductLinks(null, null, unit("Gramm").id(), null,
                null, null, null, null, allStores().getFirst().id()));
        grocy.row(STORES, 1).put("active", 0); // the one it has may be inactive (REFERENCE_INACTIVE is of new ones)
        update();
        assertThat(allStores().getFirst().active()).isFalse();
        assertThat(product("A").draft().links().defaultStoreId()).isNotNull();
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-3: -1 or 2.5 is the number of no row: that is not nothing, so what GrocMan has stays
    void references_thatAreNoNumberOfARow() throws Exception {
        basicUnits();
        grocy.add(LOCATIONS, 1, "{\"name\":\"Shed\",\"active\":1,\"is_freezer\":0}");
        grocy.add(GROUPS, 1, "{\"name\":\"Food\",\"active\":1}");
        grocy.product(1, "top", GRAM);
        grocy.product(2, "A", GRAM).put("location_id", 1).put("product_group_id", 1).put(PARENT, 1);
        update();
        List<Object> before = everyProduct();
        grocy.row(PRODUCTS, 2).put("location_id", -1).put("product_group_id", 2.5).put(PARENT, -1);
        grocy.product(3, "B", GRAM).put("qu_id_stock", -1);

        JsonNode run = update();

        assertThat(everyProduct()).isEqualTo(before);
        assertThat(said(run, "VALUE_NOT_READABLE")).containsExactlyInAnyOrder(
                "2: \"parent_product_id\" is not taken over: Grocy has \"-1\" there, which GrocMan cannot read.",
                "2: \"product_group_id\" is not taken over: Grocy has \"2.5\" there, which GrocMan cannot read.",
                "2: \"location_id\" is not taken over: Grocy has \"-1\" there, which GrocMan cannot read.");
        assertThat(said(run, "STOCK_UNIT_MISSING")).singleElement().asString().startsWith("3: ").contains("No. -1 ");
        grocy.row(PRODUCTS, 2).put("location_id", 0).put("product_group_id", 0).put(PARENT, 0); // 0 is none
        assertThat(codes(update())).doesNotContain("VALUE_NOT_READABLE");
        assertThat(product("A").draft().links()).isEqualTo(new ProductLinks(null, null, unit("Gramm").id(),
                unit("Gramm").id(), unit("Gramm").id(), null, null, null, null));
    }

    @Test // FM-IMP-1, FM-IMP-5: nothing is said about changes that do not happen
    void unreadableValues_areSaidOnlyOfProductsThatFollow() throws Exception {
        basicUnits();
        create("Mine", "Gramm");
        grocy.product(1, "Mine", GRAM);
        grocy.product(2, "A", GRAM);
        update();
        for (long id = 1; id <= 2; id++) {
            grocy.row(PRODUCTS, id).put("min_stock_amount", "?").put("qu_id_purchase", PIECE);
        }
        JsonNode skipped = imported(ImportBehaviour.SKIP, Map.of());
        assertThat(codes(skipped)).doesNotContain("VALUE_NOT_READABLE", "NO_WAY_FROM_PURCHASE_UNIT");

        JsonNode run = update();

        assertThat(said(run, "VALUE_NOT_READABLE")).singleElement().asString().startsWith("2: ");
        assertThat(said(run, "NO_WAY_FROM_PURCHASE_UNIT")).singleElement().asString().startsWith("2: ");
        grocy.row(PRODUCTS, 2).put("qu_id_stock", 99); // left out
        assertThat(codes(update())).doesNotContain("VALUE_NOT_READABLE", "NO_WAY_FROM_PURCHASE_UNIT");
    }

    @Test // FM-P-1, FM-IMP-3: no product without its stock unit
    void stockUnit_missingOrInactive() throws Exception {
        basicUnits();
        grocy.add(UNITS, 5, "{\"name\":\"Tube\",\"name_plural\":\"Tuben\",\"active\":0}");
        grocy.product(1, "A", 99);
        grocy.product(2, "B", 5);
        grocy.product(3, "C", GRAM);
        productConversion(11, 1, PACK, GRAM, "10");

        JsonNode run = imported(ImportBehaviour.UPDATE, proposals());

        assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("3 1 0 0 2 0");
        assertThat(counts(run, ImportEntity.PRODUCT_CONVERSION)).isEqualTo("1 0 0 0 1 0");
        assertThat(said(run, "STOCK_UNIT_MISSING")).singleElement().asString().startsWith("1: ").contains("No. 99");
        assertThat(said(run, "STOCK_UNIT_INACTIVE")).singleElement().asString().startsWith("2: ").contains("Tube");
        assertThat(said(run, "CONVERSIONS_WITHOUT_PRODUCT")).hasSize(1);
        StoredProduct before = product("C");
        grocy.row(PRODUCTS, 3).put("name", "D").put("qu_id_stock", 99);
        assertThat(counts(update(), ImportEntity.PRODUCT)).isEqualTo("3 0 0 0 3 0");
        assertThat(storedProducts()).containsExactly(before);
        assertThat(mappings.findBySourceAndEntity(ImportSource.GROCY, ImportEntity.PRODUCT)).hasSize(1);
    }

    private void days(long id, long due, long open, long freezing, long thawing) {
        grocy.product(id, "P" + id, GRAM).put("default_best_before_days", due)
                .put("default_best_before_days_after_open", open)
                .put("default_best_before_days_after_freezing", freezing)
                .put("default_best_before_days_after_thawing", thawing);
    }

    private void requireDays(long id, boolean never, Integer due, Integer open, Integer freezing, Integer thawing) {
        assertThat(product("P" + id).draft().shelfLife()).as("product %s", id).isEqualTo(new ShelfLife(
                DueType.BEST_BEFORE, never, due, open, freezing, thawing, ChillMode.NONE, null));
    }

    @Test // FM-IMP-3, D35: never expires only when nothing else needs a due date; what fits no day stays empty
    void days_ofTheShelfLife() throws Exception {
        basicUnits();
        days(1, -1, 0, -1, 0);
        days(2, -1, 5, 0, 0);
        days(3, 0, 0, -1, 0);
        days(4, 36_500, 36_501, 2, -7);
        days(5, 3, 1, 2, 4);

        JsonNode run = update();

        requireDays(1, true, null, null, null, null);
        requireDays(2, false, null, 5, null, null);
        requireDays(3, false, null, null, null, null);
        requireDays(4, false, 36_500, null, 2, null);
        requireDays(5, false, 3, 1, 2, 4);
        assertThat(said(run, "NEVER_EXPIRES_NOT_POSSIBLE")).singleElement().asString().startsWith("2: ");
        assertThat(said(run, "DAYS_NEVER_NOT_POSSIBLE")).containsExactly("3: Due days after freezing stays empty: in "
                + "Grocy the product never expires from then on (-1), which GrocMan knows only for a product as a "
                + "whole.");
        assertThat(said(run, "VALUE_NOT_USABLE")).containsExactly(
                "4: Due days after opening is not taken over: GrocMan cannot store 36501.",
                "4: Due days after thawing is not taken over: GrocMan cannot store -7.");
        change("P1", draft -> new ProductDraft(draft.name(), null, draft.kind(), null, true, draft.links(),
                draft.behaviour(), draft.amounts(), new ShelfLife(DueType.BEST_BEFORE, false, 9, null, null, null,
                        ChillMode.DAYS_BEFORE_DUE, 3), null, List.of()));
        run = update(); // D35: the chill mode is the user's and needs a due date
        assertThat(said(run, "NEVER_EXPIRES_NOT_POSSIBLE")).hasSize(2);
        assertThat(product("P1").draft().shelfLife()).isEqualTo(new ShelfLife(DueType.BEST_BEFORE, false, null,
                null, null, null, ChillMode.DAYS_BEFORE_DUE, 3));
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-3: -1 is understood and empties the field; what means nothing leaves what GrocMan has
    void days_thatWereOthersBefore() throws Exception {
        basicUnits();
        for (long id = 1; id <= 5; id++) {
            days(id, 3, 1, 2, 4);
        }
        update();
        for (String column : List.of("", "_after_open", "_after_freezing", "_after_thawing")) {
            grocy.row(PRODUCTS, 1).put("default_best_before_days" + column, -1);
            grocy.row(PRODUCTS, 2).put("default_best_before_days" + column, 0);
            grocy.row(PRODUCTS, 3).put("default_best_before_days" + column, -2);
            grocy.row(PRODUCTS, 4).put("default_best_before_days" + column, 2.5);
        }
        grocy.row(PRODUCTS, 5).put("default_best_before_days_after_open", -1)
                .put("default_best_before_days_after_freezing", -1).put("default_best_before_days_after_thawing", -1);

        JsonNode run = update();

        requireDays(1, true, null, null, null, null);
        requireDays(2, false, null, null, null, null);
        requireDays(3, false, 3, 1, 2, 4);
        requireDays(4, false, 3, 1, 2, 4);
        requireDays(5, false, 3, null, null, null);
        assertThat(said(run, "DAYS_NEVER_NOT_POSSIBLE")).singleElement().asString()
                .startsWith("5: Due days after freezing ");
        assertThat(said(run, "VALUE_NOT_USABLE")).hasSize(8);
        requireSecondImportChangesNothing();
    }

    @ParameterizedTest // FM-IMP-3: Grocy acts after opening and thawing only on days above 0: -1 is nothing, like 0
    @ValueSource(strings = {"_after_open", "_after_thawing"})
    void daysBelowNothing_areNone(String column) throws Exception {
        basicUnits();
        days(1, 3, 1, 2, 4);
        update();
        grocy.row(PRODUCTS, 1).put("default_best_before_days" + column, -1);

        JsonNode run = update();

        boolean open = column.equals("_after_open");
        requireDays(1, false, 3, open ? null : 1, 2, open ? 4 : null);
        assertThat(codes(run)).doesNotContain("DAYS_NEVER_NOT_POSSIBLE", "VALUE_NOT_USABLE");
        requireSecondImportChangesNothing();
    }

    private void tare(long id, long unit, String tare) {
        grocy.product(id, "P" + id, unit).put("enable_tare_weight_handling", 1)
                .put("tare_weight", new BigDecimal(tare));
    }

    private List<String> tares() {
        return storedProducts().stream().map(product -> product.draft().name() + " "
                + (product.draft().amounts().tareWeight() == null ? "-" : product.draft().amounts().tareWeight()
                        .stripTrailingZeros().toPlainString())).toList();
    }

    @Test // FM-CT-2, FM-U-3: Grocy has the tare in the stock unit, GrocMan in grams
    void tare_isConvertedToGrams() throws Exception {
        basicUnits();
        tare(1, GRAM, "450");
        tare(2, KILO, "0.45");
        tare(3, PACK, "0.5");
        tare(4, PIECE, "2");
        tare(5, KILO, "0.45");
        grocy.row(PRODUCTS, 5).put("enable_tare_weight_handling", 0);
        tare(6, PACK, "2"); // by the conversion of its parent
        grocy.row(PRODUCTS, 6).put(PARENT, 3);
        tare(7, KILO, "100000000");
        tare(8, GRAM, "0.00001");
        tare(9, PIECE, "0");
        productConversion(11, 3, PACK, GRAM, "250");

        JsonNode run = update();

        assertThat(tares()).containsExactlyInAnyOrder("P1 450", "P2 450", "P3 125", "P4 -", "P5 -", "P6 500", "P7 -",
                "P8 -", "P9 0");
        assertThat(said(run, "TARE_WITHOUT_WAY")).containsExactly("4: The tare weight stays empty: GrocMan keeps it "
                + "in grams, and no conversion leads there from the stock unit. In Grocy it is 2 Stück.");
        assertThat(said(run, "TARE_OUT_OF_RANGE")).containsExactly("7: The tare weight stays empty: in grams, "
                + "100000000 Kilogramm is too much or too little for GrocMan.", "8: The tare weight stays empty: in "
                + "grams, 0.00001 Gramm is too much or too little for GrocMan.");
        requireSecondImportChangesNothing();

        grocy.row(CONVERSIONS, 11).put("factor", 200);
        productConversion(12, 4, PIECE, GRAM, "30");
        grocy.row(PRODUCTS, 1).put("qu_id_stock", KILO);
        grocy.row(PRODUCTS, 2).put("qu_id_stock", PIECE);
        run = update();
        assertThat(tares()).containsExactlyInAnyOrder("P1 450000", "P2 -", "P3 100", "P4 60", "P5 -", "P6 400",
                "P7 -", "P8 -", "P9 0");
        assertThat(said(run, "TARE_WITHOUT_WAY")).singleElement().asString().startsWith("2: ");
        requireSecondImportChangesNothing();
    }

    @Test // FM-CT-2, D32: the conversion of the product counts more than the global one, also in another measure
    void tare_byTheMoreSpecificConversion() throws Exception {
        basicUnits();
        conversion(11, PACK, GRAM, "500");
        tare(1, PACK, "2");
        productConversion(12, 1, PACK, KILO, "0.3");
        tare(2, PACK, "2");

        update();

        assertThat(tares()).containsExactlyInAnyOrder("P1 600", "P2 1000");
        requireSecondImportChangesNothing();
    }

    @Test // FM-CT-2: without the gram there is nothing to convert to
    void tare_withoutGram() throws Exception {
        basicUnits();
        doReturn(Optional.empty()).when(AopTestUtils.<UnitService>getTargetObject(units))
                .findShippedId(ShippedUnit.GRAM);
        tare(1, KILO, "0.45");

        JsonNode run = update();

        assertThat(tares()).containsExactly("P1 -");
        assertThat(said(run, "TARE_WITHOUT_GRAM")).containsExactly("1: The tare weight stays empty: GrocMan keeps it "
                + "in grams, but the unit gram was deleted. In Grocy it is 0.45 Kilogramm.");
    }

    private void amounts(long id, String minimum, String quick, int tareSwitch, String tare) {
        grocy.product(id, "P" + id, GRAM).put("min_stock_amount", new BigDecimal(minimum))
                .put("quick_consume_amount", new BigDecimal(quick)).put("enable_tare_weight_handling", tareSwitch)
                .put("tare_weight", new BigDecimal(tare));
    }

    private void requireAmounts(long id, String minimum, String quick, String tare) {
        requireAmounts(id, product("P" + id), minimum, quick, tare);
    }

    private static void requireAmounts(long id, StoredProduct product, String minimum, String quick, String tare) {
        ProductAmounts amounts = product.draft().amounts();
        List<String> found = new ArrayList<>();
        for (BigDecimal amount : new BigDecimal[] {amounts.minStockAmount(), amounts.quickConsumeAmount(),
            amounts.tareWeight()}) {
            found.add(amount == null ? "-" : amount.stripTrailingZeros().toPlainString());
        }
        assertThat(found).as("product %s", id).containsExactly(minimum, quick, tare);
    }

    @Test // FM-IMP-3: rounded half up, named when more than the noise of floating-point numbers is lost
    void amounts_ofTheProduct() throws Exception {
        basicUnits();
        amounts(1, "0.30000000000000004", "0.33335", 1, "450.5");
        amounts(2, "0", "0.00004", 0, "450.5");
        amounts(3, "-1", "0", 1, "0");
        amounts(4, "0.00005", "100000000000", 1, "-3");

        JsonNode run = update();

        requireAmounts(1, "0.3", "0.3334", "450.5");
        requireAmounts(2, "-", "-", "-");
        requireAmounts(3, "-", "-", "0");
        requireAmounts(4, "0.0001", "-", "-");
        assertThat(said(run, "AMOUNT_ROUNDED")).containsExactly("1: Quick consume amount: 0.33335 is rounded to "
                + "0.3334.", "4: Minimum stock: 0.00005 is rounded to 0.0001.");
        assertThat(said(run, "VALUE_NOT_USABLE")).containsExactly(
                "2: Quick consume amount is not taken over: GrocMan cannot store 0.00004.",
                "3: Minimum stock is not taken over: GrocMan cannot store -1.",
                "4: Quick consume amount is not taken over: GrocMan cannot store 100000000000.",
                "4: Tare weight is not taken over: GrocMan cannot store -3.");
        requireSecondImportChangesNothing();
    }

    @Test // FM-P-3: a product whose stock the user does not track any more has no minimum stock
    void minimumStock_ofAProductThatIsNotTracked() throws Exception {
        basicUnits();
        amounts(1, "4", "1", 0, "0");
        update();
        change("P1", draft -> new ProductDraft(draft.name(), null, draft.kind(), null, true, draft.links(),
                new ProductBehaviour(false, true, true, false, false), new ProductAmounts(null, null, null),
                draft.shelfLife(), null, List.of()));

        JsonNode run = update();

        assertThat(codes(run)).contains("MIN_STOCK_NOT_TRACKED");
        assertThat(product("P1").draft().behaviour().stockTracked()).isFalse();
        requireAmounts(1, "-", "1", "-");
    }

    @Test // FM-NU-2: the energy of one stock unit; values for another amount are the user's
    void energy_ofOneStockUnit() throws Exception {
        basicUnits();
        grocy.product(1, "A", PIECE).put("calories", new BigDecimal("77.5"));
        grocy.product(2, "B", GRAM).put("calories", -3);
        update();
        requireAmount(product("A").draft().nutrition().values().energyKcal(), "77.5");
        assertThat(product("B").draft().nutrition()).isNull();
        NutritionDraft per100 = new NutritionDraft(new BigDecimal("100"), unit("Gramm").id(),
                NutritionValues.UNKNOWN.withEnergy(new BigDecimal("155")));
        change("A", draft -> withNutrition(draft, per100));

        JsonNode run = update();

        assertThat(said(run, "NUTRITION_KEPT")).hasSize(1);
        requireAmount(product("A").draft().nutrition().values().energyKcal(), "155");
        requireSecondImportChangesNothing();
    }

    @Test // FM-NU-1, FM-IMP-3: 1 kcal = 4.184 kJ, fine enough for one gram
    void energy_inKilojoules() throws Exception {
        basicUnits();
        JsonNode config = json.readTree(FakeGrocy.recorded("system-config.json"));
        grocy.answers(FakeGrocy.CONFIG, 200, json.writeValueAsString(((ObjectNode) config).put("ENERGY_UNIT", "kJ")));
        grocy.product(1, "A", GRAM).put("calories", new BigDecimal("14.2"));
        update();
        requireAmount(product("A").draft().nutrition().values().energyKcal(), "3.3939");
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-3: longer than GrocMan stores; Grocy keeps HTML
    void description_isPlainAndCut() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM).put("description", "<p>" + "a".repeat(1990) + "</p><p>bcdefghijklm</p>");

        JsonNode run = update();

        assertThat(product("A").draft().description()).hasSize(2000).endsWith("a\nbcdefghij");
        assertThat(said(run, "DESCRIPTION_SHORTENED")).singleElement().asString().contains("2000");
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-3: each field without counterpart is named once, with the number of products where it is set
    void droppedFields_areNamedOnce() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM).put("no_own_stock", 1).put("qu_id_price", PACK).put("quick_open_amount", 2);
        grocy.product(2, "B", GRAM).put("no_own_stock", 1).put("qu_id_purchase", PACK).put("qu_id_price", PACK);
        grocy.row(PRODUCTS, 2).putObject("userfields").put("herkunft", "x");

        JsonNode run = update();

        assertThat(said(run, "FIELD_DROPPED")).containsExactly(
                "-: GrocMan does not have \"Unit of prices\" of Grocy. Products it was set for: 1.",
                "-: GrocMan does not have \"Never has stock of its own\" of Grocy. Products it was set for: 2.",
                "-: GrocMan does not have \"Quick open amount\" of Grocy. Products it was set for: 1.");
        assertThat(product("A").draft().behaviour().stockTracked()).isTrue();
        assertThat(codes(run)).doesNotContain("OPENED_COUNTS_AS_MISSING");
    }

    // --- Parents (FM-P-2) -------------------------------------------------------------------------------------------

    @Test // FM-P-2: one level, whatever the order; circles have no parents
    void parents_haveOneLevel() throws Exception {
        basicUnits();
        grocy.product(1, "leaf", GRAM).put(PARENT, 2); // before its parents
        grocy.product(2, "middle", GRAM).put(PARENT, 3);
        grocy.product(3, "top", GRAM);
        grocy.product(4, "circle a", GRAM).put(PARENT, 5);
        grocy.product(5, "circle b", GRAM).put(PARENT, 4);
        grocy.product(6, "tail", GRAM).put(PARENT, 4);
        grocy.product(7, "itself", GRAM).put(PARENT, 7);
        grocy.product(8, "orphan", GRAM).put(PARENT, 99);
        grocy.product(9, "old", GRAM).put("active", 0);
        grocy.product(10, "child of old", GRAM).put(PARENT, 9);

        JsonNode run = update();

        assertThat(parentOf("leaf")).isEqualTo("top");
        assertThat(parentOf("middle")).isEqualTo("top");
        assertThat(parentOf("tail")).isEqualTo("circle a");
        for (String alone : List.of("top", "circle a", "circle b", "itself", "orphan", "child of old")) {
            assertThat(parentOf(alone)).as(alone).isNull();
        }
        assertThat(said(run, "PARENT_FLATTENED")).singleElement().asString().startsWith("1: ").contains("\"middle\"",
                "\"top\"");
        assertThat(said(run, "PARENT_CIRCLE")).extracting(text -> text.substring(0, 1))
                .containsExactly("4", "5", "7");
        assertThat(said(run, "PARENT_MISSING")).singleElement().asString().startsWith("8: ").contains("No. 99");
        assertThat(said(run, "REFERENCE_INACTIVE")).containsExactly("10: Parent product stays empty: \"old\" is "
                + "inactive.");
        requireSecondImportChangesNothing();
        grocy.row(PRODUCTS, 3).put("active", 0); // the present parent may be inactive
        grocy.row(PRODUCTS, 2).put(PARENT, 9);
        update();
        assertThat(parentOf("leaf")).isNull(); // its topmost one is another one now, and inactive
        requireSecondImportChangesNothing();
    }

    @Test // FM-P-2, FM-IMP-1: the hierarchy of products the import does not change stays
    void parents_besideProductsOfGrocMan() throws Exception {
        basicUnits();
        long top = create("top", "Gramm");
        create("foreign", "Gramm");
        change("foreign", draft -> withParent(draft, top));
        grocy.product(1, "foreign", GRAM);
        grocy.product(2, "below foreign", GRAM).put(PARENT, 1);
        grocy.product(3, "own", GRAM);
        grocy.product(4, "above", GRAM);
        update();
        assertThat(parentOf("below foreign")).isEqualTo("top");

        create("child by hand", "Gramm");
        change("child by hand", draft -> withParent(draft, product("own").id()));
        grocy.row(PRODUCTS, 3).put(PARENT, 4);
        grocy.product(6, "top", GRAM); // the parent in GrocMan of a product that is not changed, known to Grocy now
        grocy.product(5, "below own", GRAM).put(PARENT, 3);
        JsonNode run = update();

        assertThat(said(run, "PARENT_HAS_CHILDREN")).singleElement().asString().startsWith("3: ");
        assertThat(parentOf("below foreign")).isEqualTo("top");
        assertThat(parentOf("own")).isNull();
        assertThat(parentOf("below own")).isEqualTo("own");
        assertThat(parentOf("child by hand")).isEqualTo("own");
        requireSecondImportChangesNothing();
    }

    @Test // FM-P-2: a parent becomes a child and a child a parent in one run
    void parents_canBeTurnedRound() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        grocy.product(2, "B", GRAM).put(PARENT, 1);
        update();
        grocy.row(PRODUCTS, 1).put(PARENT, 2);
        grocy.row(PRODUCTS, 2).putNull(PARENT);
        grocy.product(3, "new", GRAM);
        grocy.product(4, "C", GRAM).put(PARENT, 3);
        update();
        assertThat(parentOf("A")).isEqualTo("B");
        assertThat(parentOf("B")).isNull();
        assertThat(parentOf("C")).isEqualTo("new");
        requireSecondImportChangesNothing();
    }

    // --- Conversions of products (FM-U-1, FM-U-3) -------------------------------------------------------------------

    private void productConversion(long id, long product, long from, long to, String factor) {
        grocy.add(CONVERSIONS, id, "{\"from_qu_id\":" + from + ",\"to_qu_id\":" + to + ",\"factor\":" + factor
                + ",\"product_id\":" + product + "}");
    }

    @Test // FM-U-1, FM-IMP-3: the rules of the global conversions, for each product by itself
    void conversionsOfProducts() throws Exception {
        basicUnits();
        for (long id = 1; id <= 4; id++) {
            grocy.product(id, "P" + id, GRAM).put("qu_id_purchase", PACK);
        }
        productConversion(11, 1, GRAM, PACK, "0.002");
        productConversion(12, 1, PACK, GRAM, "500");
        productConversion(13, 1, KILO, GRAM, "1000"); // repeats what counts for every product
        productConversion(14, 2, PACK, GRAM, "333.3333333");
        productConversion(15, 2, PACK, 99, "3");
        productConversion(16, 3, PACK, GRAM, "1");
        productConversion(17, 88, PACK, GRAM, "3"); // of a product that is gone
        productConversion(18, 2, GRAM, KILO, "0.002"); // another one than for every product

        JsonNode preview = preview(ImportBehaviour.UPDATE);
        assertThat(preview.path("questions").valueStream().map(question -> question.path("key").asString()))
                .containsExactly("PRODUCT_CONVERSION:16:CONVERSION_OF_ONE");
        assertThat(preview.path("hints").valueStream()
                .filter(hint -> hint.path("code").asString().equals("NO_WAY_FROM_PURCHASE_UNIT"))
                .map(hint -> hint.path("recordName").asString())).containsExactly("P3", "P4");
        JsonNode run = imported(ImportBehaviour.UPDATE, answersOf(preview));

        assertThat(counts(run, ImportEntity.PRODUCT_CONVERSION)).isEqualTo("7 3 0 1 3 0");
        assertThat(conversionTexts()).containsExactlyInAnyOrder("P1: 1 Gramm = 0.002 Packung",
                "P2: 1 Packung = 333.333333 Gramm", "P2: 1 Gramm = 0.002 Kilogramm");
        assertThat(codes(run)).contains("CONVERSION_ROUNDED", "CONVERSION_UNIT_MISSING", "CONVERSION_NOT_CONFIRMED");
        assertThat(said(run, "CONVERSIONS_WITHOUT_PRODUCT")).singleElement().asString().contains("No. 88");
        // FM-U-3: GrocMan saves such a product, so it keeps its purchase unit
        assertThat(product("P4").draft().links().purchaseUnitId()).isEqualTo(unit("Packung").id());
        assertThat(said(run, "NO_WAY_FROM_PURCHASE_UNIT")).containsExactly("3: No conversion leads from the "
                + "purchase unit Packung to the stock unit Gramm. Purchases in Packung are possible only once one is "
                + "entered.", "4: No conversion leads from the purchase unit Packung to the stock unit Gramm. "
                + "Purchases in Packung are possible only once one is entered.");
        requireSecondImportChangesNothing();

        grocy.row(CONVERSIONS, 11).put("factor", new BigDecimal("0.001"));
        grocy.row(CONVERSIONS, 12).put("factor", 1000);
        grocy.remove(CONVERSIONS, 18);
        run = update();
        assertThat(counts(run, ImportEntity.PRODUCT_CONVERSION)).isEqualTo("6 0 1 2 3 0");
        assertThat(conversionTexts()).contains("P1: 1 Gramm = 0.001 Packung", "P2: 1 Gramm = 0.002 Kilogramm");
        assertThat(said(run, "GONE_IN_SOURCE")).hasSize(1);
    }

    @Test // FM-U-3: the conversion of the parent leads a child from its purchase unit to its stock unit
    void wayThroughTheParent() throws Exception {
        basicUnits();
        long top = create("top", "Gramm");
        conversions.createForProduct(top, new ConversionDraft(unit("Packung").id(), unit("Gramm").id(),
                new BigDecimal("250"), null));
        grocy.product(1, "top", GRAM);
        grocy.product(2, "child", GRAM).put(PARENT, 1).put("qu_id_purchase", PACK);
        grocy.product(3, "new top", KILO);
        productConversion(11, 3, PACK, GRAM, "250");
        grocy.product(4, "new child", KILO).put(PARENT, 3).put("qu_id_purchase", PACK); // g and kg: for every product

        assertThat(codesOf(preview(ImportBehaviour.UPDATE).path("hints"))).doesNotContain("NO_WAY_FROM_PURCHASE_UNIT");
        assertThat(codes(update())).doesNotContain("NO_WAY_FROM_PURCHASE_UNIT");
    }

    @Test // FM-IMP-1: a conversion the user entered for an imported product keeps its factor
    void conversionOfTheUser_isKept() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        update();
        conversions.createForProduct(product("A").id(), new ConversionDraft(unit("Packung").id(),
                unit("Gramm").id(), new BigDecimal("250"), "mine"));
        productConversion(11, 1, PACK, GRAM, "300");

        assertThat(codes(update())).contains("CONVERSION_KEPT");
        assertThat(conversionTexts()).containsExactly("A: 1 Packung = 250 Gramm");
    }

    // --- Units called otherwise (FM-IMP-1) --------------------------------------------------------------------------

    @Test // FM-IMP-1, FM-IMP-5: amounts are in the unit of the mapping, and the log says so once per unit
    void unitCalledOtherwise_isNamedOnce() throws Exception {
        basicUnits();
        grocy.product(1, "A", PACK);
        grocy.product(2, "B", GRAM).put("qu_id_purchase", PACK);
        update();
        grocy.row(UNITS, PACK).put("name", "Beutel");

        JsonNode run = update();

        assertThat(said(run, "UNIT_CALLED_OTHERWISE")).containsExactly("-: The unit \"Beutel\" of Grocy is "
                + "\"Packung\" in GrocMan. Products that use it: 2. Their amounts are in \"Packung\".");
        assertThat(product("A").draft().links().stockUnitId()).isEqualTo(unit("Packung").id());
    }

    // --- Rows that are left out this time -------------------------------------------------------------------------

    @Test // FM-IMP-1, Q-SEC-9: the product of a row Grocy still has is not free, whatever that row is called now
    void productOfALeftOutRow_isNotFree() throws Exception {
        basicUnits();
        for (long id = 1; id <= 3; id++) {
            grocy.product(id, "Milk" + id, GRAM).put("min_stock_amount", 5);
        }
        update();
        List<StoredProduct> before = storedProducts();
        grocy.row(PRODUCTS, 1).put("description", "see " + FakeGrocy.KEY);
        grocy.row(PRODUCTS, 2).put("name", "x".repeat(101));
        grocy.row(PRODUCTS, 3).put("qu_id_stock", 99);
        for (long id = 1; id <= 3; id++) {
            grocy.product(10 + id, "Milk" + id, GRAM).put("min_stock_amount", 77);
        }

        JsonNode run = update();

        assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("6 3 0 0 3 0");
        assertThat(storedProducts()).startsWith(before.toArray(StoredProduct[]::new)).hasSize(6);
        assertThat(names()).endsWith("Milk1 (2)", "Milk2 (2)", "Milk3 (2)");
        for (long id = 1; id <= 3; id++) {
            assertThat(mappingOf(ImportEntity.PRODUCT, id).getInternalId()).isEqualTo(product("Milk" + id).id());
            assertThat(mappingOf(ImportEntity.PRODUCT, 10 + id).getInternalId())
                    .isEqualTo(product("Milk" + id + " (2)").id());
        }
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-1: a row that is gone from Grocy frees its product: made anew there, it is the same one
    void productOfAGoneRow_followsTheNewRowOfItsName() throws Exception {
        basicUnits();
        grocy.product(1, "Milk", GRAM).put("min_stock_amount", 5);
        update();
        long id = product("Milk").id();
        grocy.remove(PRODUCTS, 1);
        grocy.product(2, "Milk", GRAM).put("min_stock_amount", 77);

        JsonNode run = update();

        assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("1 0 1 0 0 0");
        assertThat(said(run, "PRODUCT_OF_GONE_ROW")).containsExactly("2: This product of GrocMan was No. 1 in Grocy, "
                + "which no longer exists there. It is No. 2 from now on, because the name is the same.");

        assertThat(product("Milk").id()).isEqualTo(id);
        requireAmount(product("Milk").draft().amounts().minStockAmount(), "77");
        assertThat(names()).containsExactly("Milk");
        requireSecondImportChangesNothing();
        assertThat(codes(update())).doesNotContain("PRODUCT_OF_GONE_ROW"); // said once
        grocy.remove(PRODUCTS, 2);
        grocy.product(3, "Milk", GRAM).put("min_stock_amount", 77);
        assertThat(said(update(), "PRODUCT_OF_GONE_ROW")).singleElement().asString().startsWith("3: ")
                .contains("No. 2 in Grocy"); // the last one
    }

    @Test // FM-IMP-1, FM-IMP-5: the product belongs to the new row also when GrocMan refuses what that row says
    void productOfAGoneRow_isNamedAlsoWhenItIsRefused() throws Exception {
        basicUnits();
        grocy.add(LOCATIONS, 1, "{\"name\":\"L\",\"active\":1,\"is_freezer\":0}");
        grocy.product(1, "Milk", GRAM).put("location_id", 1);
        update();
        try {
            buy("Milk");
            StoredProduct before = product("Milk");
            grocy.remove(PRODUCTS, 1);
            grocy.product(2, "Milk", PACK).put("location_id", 1).put("calories", "?"); // no way from g

            JsonNode run = update();

            assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("1 0 0 0 1 0");
            assertThat(product("Milk")).isEqualTo(before);
            assertThat(said(run, "PRODUCT_REFUSED")).singleElement().asString().startsWith("2: ");
            assertThat(codes(run)).doesNotContain("VALUE_NOT_READABLE");
            assertThat(said(run, "PRODUCT_OF_GONE_ROW")).singleElement().asString().startsWith("2: ")
                    .contains("No. 1 in Grocy");
            assertThat(mappingOf(ImportEntity.PRODUCT, 2).getInternalId()).isEqualTo(before.id());
        } finally {
            deleteStock();
        }
    }

    @Test // FM-P-2, FM-IMP-3: a parent whose row is left out stays the parent; only Grocy takes it away
    void parentOfALeftOutRow_isKept() throws Exception {
        basicUnits();
        grocy.product(10, "top of 1", GRAM);
        for (long id = 1; id <= 4; id++) {
            grocy.product(id, "parent" + id, GRAM);
            grocy.product(20 + id, "child" + id, GRAM).put(PARENT, id);
        }
        grocy.row(PRODUCTS, 1).put(PARENT, 10);
        update();
        assertThat(parentOf("child1")).isEqualTo("top of 1");
        List<Object> before = everyProduct();
        grocy.row(PRODUCTS, 1).put("name", "\u0007");
        grocy.row(PRODUCTS, 2).put("name", "x".repeat(101));
        grocy.row(PRODUCTS, 3).put("description", FakeGrocy.KEY);
        grocy.row(PRODUCTS, 4).put("qu_id_stock", 99);

        JsonNode run = update();

        assertThat(everyProduct()).isEqualTo(before);
        assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("9 0 0 5 4 0");
        assertThat(codes(run)).doesNotContain("PARENT_MISSING");
        for (long id = 1; id <= 4; id++) {
            grocy.product(30 + id, "new child" + id, GRAM).put(PARENT, id);
        }
        update();
        assertThat(List.of(parentOf("new child1"), parentOf("new child2"), parentOf("new child3"),
                parentOf("new child4"))).containsExactly("top of 1", "parent2", "parent3", "parent4");
        requireSecondImportChangesNothing();

        grocy.row(PRODUCTS, 21).putNull(PARENT);
        grocy.row(PRODUCTS, 22).put(PARENT, 10);
        grocy.remove(PRODUCTS, 3);
        run = update();
        assertThat(parentOf("child1")).isNull();
        assertThat(parentOf("child2")).isEqualTo("top of 1");
        assertThat(parentOf("child3")).isNull();
        assertThat(parentOf("child4")).isEqualTo("parent4");
        assertThat(said(run, "PARENT_MISSING")).extracting(text -> text.substring(0, 2)).containsExactly("23", "33");
    }

    @Test // FM-P-2: a child keeps a parent that has become inactive
    void inactiveParent_isKeptByItsChild() throws Exception {
        basicUnits();
        grocy.product(1, "top", GRAM);
        grocy.product(2, "child", GRAM).put(PARENT, 1);
        update();
        grocy.row(PRODUCTS, 1).put("active", 0);
        grocy.product(3, "new child", GRAM).put(PARENT, 1);

        JsonNode run = update();

        assertThat(product("top").draft().active()).isFalse();
        assertThat(parentOf("child")).isEqualTo("top");
        assertThat(parentOf("new child")).isNull();
        assertThat(said(run, "REFERENCE_INACTIVE")).singleElement().asString().startsWith("3: ");
        requireSecondImportChangesNothing();
    }

    // --- Another stock unit (FM-U-6, D68) ---------------------------------------------------------------------------

    @Test // FM-U-6, D68: stock is converted with the conversions of this import; without a way the product stays
    void changedStockUnit_followsTheRules() throws Exception {
        basicUnits();
        grocy.add(LOCATIONS, 1, "{\"name\":\"L\",\"active\":1,\"is_freezer\":0}");
        grocy.product(1, "A", GRAM).put("calories", 3).put("location_id", 1);
        grocy.product(2, "B", GRAM).put("location_id", 1);
        update();
        StockClient stock = new StockClient(mvc, json, units, users);
        try {
            stock.purchase("productId", product("A").id(), "amount", 500, "unit", "g");
            stock.purchase("productId", product("B").id(), "amount", 500, "unit", "g");
            productConversion(11, 1, PACK, GRAM, "250");
            List.of("qu_id_stock", "qu_id_purchase", "qu_id_consume")
                    .forEach(column -> grocy.row(PRODUCTS, 1).put(column, PACK));
            grocy.row(PRODUCTS, 1).put("min_stock_amount", 2).put("calories", 750);
            grocy.row(PRODUCTS, 2).put("qu_id_stock", PACK).put("name", "B changed");
            StoredProduct before = product("B");

            JsonNode run = update();

            assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("2 0 1 0 1 0");
            assertThat(product("A").draft()).satisfies(draft -> {
                assertThat(draft.links().stockUnitId()).isEqualTo(unit("Packung").id());
                requireAmount(draft.amounts().minStockAmount(), "2");
                assertThat(draft.nutrition().refUnitId()).isEqualTo(unit("Packung").id());
                requireAmount(draft.nutrition().values().energyKcal(), "750");
            });
            assertThat(stockEntries.findAll()).extracting(entry -> entry.getContent().amount()
                    .stripTrailingZeros().toPlainString()).containsExactlyInAnyOrder("2", "500");
            assertThat(product("B")).isEqualTo(before);
            assertThat(said(run, "PRODUCT_REFUSED")).singleElement().asString().startsWith(
                    "2: Not taken over. Stock unit: ").contains("Gramm", "Packung").doesNotContain("{");
            assertThat(counts(update(), ImportEntity.PRODUCT)).isEqualTo("2 0 0 1 1 0"); // nothing but the refused one
            assertThat(product("B")).isEqualTo(before);
        } finally {
            deleteStock();
        }
    }

    private void deleteStock() {
        stockBookings.deleteAll();
        stockTransactions.deleteAll();
        stockEntries.deleteAll();
        answeredBookings.deleteAll();
    }

    private void buy(String... names) throws Exception {
        StockClient stock = new StockClient(mvc, json, units, users);
        for (String name : names) {
            stock.purchase("productId", product(name).id(), "amount", 500, "unit", "g");
        }
    }

    private List<ConversionView> conversionsOf(String name) {
        return productConversions().stream().filter(view -> view.product().name().equals(name)).toList();
    }

    @Test // FM-U-6, D68: a refused product is unchanged in every part, its conversions included; the others follow
    void refusedProduct_keepsItsConversions() throws Exception {
        basicUnits();
        grocy.add(LOCATIONS, 1, "{\"name\":\"L\",\"active\":1,\"is_freezer\":0}");
        for (long id = 1; id <= 4; id++) {
            grocy.product(id, "P" + id, GRAM).put("location_id", 1);
            productConversion(10 + id, id, PIECE, GRAM, "100");
        }
        update();
        try {
            buy("P1", "P2", "P3");
            List<ConversionView> ofRefused = conversionsOf("P1");
            StoredProduct refused = product("P1");
            for (long id = 1; id <= 4; id++) {
                grocy.row(CONVERSIONS, 10 + id).put("factor", 120);
            }
            grocy.row(PRODUCTS, 1).put("qu_id_stock", PACK).put("name", "renamed"); // no way from g
            grocy.row(PRODUCTS, 1).put("calories", "?").put("min_stock_amount", 0.33335)
                    .put("qu_id_purchase", PIECE);
            productConversion(21, 1, PIECE, KILO, "0.33333333333");
            grocy.row(PRODUCTS, 2).put("qu_id_stock", PACK); // the way comes with this import
            productConversion(22, 2, PACK, GRAM, "250");
            grocy.row(PRODUCTS, 3).put("min_stock_amount", 4);
            grocy.product(5, "P5", GRAM);
            productConversion(25, 5, PACK, GRAM, "7");

            JsonNode preview = preview(ImportBehaviour.UPDATE);
            assertThat(preview.path("hints").valueStream()
                    .filter(hint -> hint.path("code").asString().equals("STOCK_UNIT_CHANGE_NOT_CHECKED"))
                    .map(hint -> hint.path("recordName").asString() + hint.path("arguments")))
                    .containsExactly("renamed[\"Gramm\",\"Packung\"]", "P2[\"Gramm\",\"Packung\"]");
            JsonNode run = update();

            assertThat(codes(run)).contains("PRODUCT_REFUSED").doesNotContain("STOCK_UNIT_CHANGE_NOT_CHECKED",
                    "VALUE_NOT_READABLE", "AMOUNT_ROUNDED", "NO_WAY_FROM_PURCHASE_UNIT", "CONVERSION_ROUNDED");
            assertThat(codesOf(preview.path("hints"))).contains("VALUE_NOT_READABLE", "AMOUNT_ROUNDED",
                    "NO_WAY_FROM_PURCHASE_UNIT", "CONVERSION_ROUNDED");
            assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("5 1 2 1 1 0");
            assertThat(counts(run, ImportEntity.PRODUCT_CONVERSION)).isEqualTo("7 2 3 0 2 0");
            assertThat(product("P1")).isEqualTo(refused);
            assertThat(conversionsOf("P1")).isEqualTo(ofRefused); // not even the version
            assertThat(conversionTexts()).containsExactlyInAnyOrder("P1: 1 Stück = 100 Gramm",
                    "P2: 1 Stück = 120 Gramm", "P3: 1 Stück = 120 Gramm", "P4: 1 Stück = 120 Gramm",
                    "P2: 1 Packung = 250 Gramm", "P5: 1 Packung = 7 Gramm");
            assertThat(conversionsOf("P2")).extracting(ConversionView::version).containsExactly(1L, 0L);
            assertThat(product("P2").draft().links().stockUnitId()).isEqualTo(unit("Packung").id());
            assertThat(stockEntries.findAll()).extracting(entry -> entry.getContent().amount()
                    .stripTrailingZeros().toPlainString()).containsExactlyInAnyOrder("500", "2", "500");
            assertThat(mappings.findBySourceAndEntity(ImportSource.GROCY, ImportEntity.PRODUCT_CONVERSION))
                    .extracting(ImportMapping::getExternalId).doesNotContain("21").hasSize(6);

            JsonNode again = update();
            assertThat(counts(again, ImportEntity.PRODUCT)).isEqualTo("5 0 0 4 1 0");
            assertThat(counts(again, ImportEntity.PRODUCT_CONVERSION)).isEqualTo("7 0 0 5 2 0");
            assertThat(conversionsOf("P1")).isEqualTo(ofRefused);
        } finally {
            deleteStock();
        }
    }

    @Test // FM-U-6, FM-U-3: a child whose only way was a conversion of its refused parent is refused as well
    void refusedParent_takesTheWayOfItsChild() throws Exception {
        basicUnits();
        grocy.add(LOCATIONS, 1, "{\"name\":\"L\",\"active\":1,\"is_freezer\":0}");
        grocy.product(1, "top", GRAM).put("location_id", 1);
        grocy.product(2, "child", GRAM).put("location_id", 1).put(PARENT, 1);
        update();
        try {
            buy("top", "child");
            List<Object> before = everyProduct();
            productConversion(11, 1, PACK, GRAM, "250");
            grocy.row(PRODUCTS, 1).put("qu_id_stock", PIECE);
            grocy.row(PRODUCTS, 2).put("qu_id_stock", PACK);

            JsonNode run = update();

            assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("2 0 0 0 2 0");
            assertThat(counts(run, ImportEntity.PRODUCT_CONVERSION)).isEqualTo("1 0 0 0 1 0");
            assertThat(everyProduct()).isEqualTo(before);
        } finally {
            deleteStock();
        }
    }

    @Test // FM-P-2: no product is left out because of its parent, and a child of the same top keeps it
    void childOfARefusedParent_isImportedWithoutIt() throws Exception {
        basicUnits();
        grocy.add(LOCATIONS, 1, "{\"name\":\"L\",\"active\":1,\"is_freezer\":0}");
        grocy.product(1, "Q", GRAM);
        grocy.product(2, "Par", GRAM).put(PARENT, 1).put("location_id", 1);
        grocy.product(3, "Old child", GRAM).put(PARENT, 2);
        grocy.product(4, "Other", GRAM);
        update();
        assertThat(parentOf("Old child")).isEqualTo("Q");
        try {
            buy("Par");
            grocy.row(PRODUCTS, 2).putNull(PARENT).put("qu_id_stock", PACK);
            grocy.row(PRODUCTS, 4).put(PARENT, 2).put("min_stock_amount", 6);
            grocy.product(5, "New child", GRAM).put(PARENT, 2);

            JsonNode run = update();

            assertThat(said(run, "PRODUCT_REFUSED")).singleElement().asString().startsWith("2: ");
            assertThat(said(run, "PARENT_MISSING")).extracting(text -> text.substring(0, 2))
                    .containsExactly("4:", "5:");
            assertThat(said(run, "PARENT_KEPT")).containsExactly(
                    "3: The parent product stays \"Q\": in Grocy it is \"Par\", which GrocMan could not change.");
            assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("5 1 1 2 1 0");
            assertThat(parentOf("New child")).isNull();
            assertThat(parentOf("Other")).isNull();
            requireAmount(product("Other").draft().amounts().minStockAmount(), "6");
            assertThat(parentOf("Par")).isEqualTo("Q");
            assertThat(parentOf("Old child")).isEqualTo("Q");
            List<Object> before = everyProduct();
            run = update(); // nothing changes any more, but the messages stay true
            assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("5 0 0 4 1 0");
            assertThat(said(run, "PARENT_MISSING")).hasSize(2);
            assertThat(said(run, "PARENT_KEPT")).hasSize(1);
            assertThat(everyProduct()).isEqualTo(before);
        } finally {
            deleteStock();
        }
    }

    // --- What the rules refuse --------------------------------------------------------------------------------------

    @Test // FM-IMP-3, FM-P-2: a refused product costs its children the parent and itself its conversions, no more
    void refusedProduct_isAMessage() throws Exception {
        basicUnits();
        grocy.product(1, "refused", GRAM);
        grocy.product(2, "child", GRAM).put(PARENT, 1);
        grocy.product(3, "other", GRAM);
        productConversion(11, 1, PACK, GRAM, "3");
        ProductSync spied = AopTestUtils.getTargetObject(productSync);
        doAnswer(call -> {
            CompletableFuture.runAsync(() -> create("REFUSED", "Gramm")).join(); // by hand, after it was read
            return call.callRealMethod();
        }).doCallRealMethod().when(spied).save(any(), any(), any());

        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(counts(run, ImportEntity.PRODUCT)).isEqualTo("3 2 0 0 1 0");
        assertThat(counts(run, ImportEntity.PRODUCT_CONVERSION)).isEqualTo("1 0 0 0 1 0");
        assertThat(names()).containsExactlyInAnyOrder("REFUSED", "child", "other");
        assertThat(parentOf("child")).isNull();
        assertThat(said(run, "PRODUCT_REFUSED")).singleElement().asString().startsWith("1: Not taken over. Name: ");
        assertThat(said(run, "PARENT_MISSING")).singleElement().asString().startsWith("2: ");
        assertThat(mappings.findBySourceAndEntity(ImportSource.GROCY, ImportEntity.PRODUCT)).hasSize(2);

        assertThat(counts(update(), ImportEntity.PRODUCT)).isEqualTo("3 0 1 2 0 0");
        assertThat(parentOf("child")).isEqualTo("REFUSED");
    }

    @Test // FM-IMP-2: a product changed after it was read refuses the stage
    void productChangedMeanwhile_refusesTheStage() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        update();
        StoredProduct product = product("A");
        TransactionTemplate stage = new TransactionTemplate(transactions);
        stage.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        stage.executeWithoutResult(status -> productSync.lock(Map.of(product.id(), product.version())));
        stage.executeWithoutResult(status -> productSync.lock(Map.of()));

        for (Map<Long, Long> stale : List.of(Map.of(product.id(), product.version() - 1), Map.of(product.id(),
                product.version(), -5L, 0L))) {
            assertThatThrownBy(() -> stage.executeWithoutResult(status -> productSync.lock(stale)))
                    .isInstanceOf(ConflictException.class);
        }
        doAnswer(call -> {
            throw new ConflictException(de.tiktak.grocman.common.error.ErrorCodes.CONCURRENT_MODIFICATION);
        }).when(AopTestUtils.<ProductSync>getTargetObject(productSync)).lock(any());
        grocy.row(PRODUCTS, 1).put("name", "B");
        JsonNode run = update();
        assertThat(run.path("status").asString()).isEqualTo("FAILED");
        assertThat(codes(run)).contains("CHANGED_MEANWHILE");
        assertThat(product("A")).isEqualTo(product);
    }

    /** Somebody changes this product after the import has read it, right before it is locked. */
    private void changedBeforeTheLock(String name) {
        doAnswer(call -> {
            CompletableFuture.runAsync(() -> change(name, draft -> new ProductDraft(draft.name(), "of the user",
                    draft.kind(), null, draft.active(), draft.links(), draft.behaviour(), draft.amounts(),
                    draft.shelfLife(), null, List.of()))).join();
            return call.callRealMethod();
        }).doCallRealMethod().when(AopTestUtils.<ProductSync>getTargetObject(productSync)).lock(any());
    }

    @Test // FM-IMP-2, FM-P-2: the parent chosen and a product with nothing but new conversions are as they were read
    void parentsAndProductsWithConversions_areLockedToo() throws Exception {
        basicUnits();
        grocy.product(1, "top", GRAM);
        grocy.product(2, "A", GRAM);
        update();
        grocy.product(3, "child", GRAM).put(PARENT, 1);
        changedBeforeTheLock("top");
        JsonNode run = update();
        assertThat(run.path("status").asString()).isEqualTo("FAILED");
        assertThat(codes(run)).contains("CHANGED_MEANWHILE");
        assertThat(names()).containsExactly("top", "A");

        update();
        productConversion(11, 2, PACK, GRAM, "3");
        changedBeforeTheLock("A");
        run = update();
        assertThat(run.path("status").asString()).isEqualTo("FAILED");
        assertThat(codes(run)).contains("CHANGED_MEANWHILE");
        assertThat(conversionTexts()).isEmpty();
    }

    @Test // FM-IMP-3, D84: "yes, they are equal" was said about one product, not about another one of its number
    void rememberedConversionOfOne_isOfItsProduct() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        productConversion(11, 1, PACK, GRAM, "1");
        JsonNode taken = imported(ImportBehaviour.UPDATE, Map.of("PRODUCT_CONVERSION:11:CONVERSION_OF_ONE", "TAKE"));
        assertThat(taken.path("status").asString()).startsWith("COMPLETED");
        assertThat(conversionTexts()).containsExactly("A: 1 Packung = 1 Gramm");
        productConversions().forEach(view -> conversions.delete(view.id(), view.version()));
        assertThat(question(preview(ImportBehaviour.UPDATE), "PRODUCT_CONVERSION:11:CONVERSION_OF_ONE")
                .path("answeredBefore").asBoolean()).isTrue();
        grocy.remove(CONVERSIONS, 11);
        grocy.product(2, "B", GRAM);
        productConversion(11, 2, PACK, GRAM, "1");

        JsonNode question = question(preview(ImportBehaviour.UPDATE), "PRODUCT_CONVERSION:11:CONVERSION_OF_ONE");

        assertThat(question.path("answeredBefore").asBoolean()).isFalse();
        assertThat(question.path("proposal").asString()).isEqualTo("LEAVE_OUT");
        assertThat(codes(update())).contains("ANSWER_MISSING");
        assertThat(conversionTexts()).isEmpty();
    }

    // --- Labels of Grocy (FM-QR-7) ----------------------------------------------------------------------------------

    private int scanned(String code, Long expected) throws Exception {
        var answer = mvc.perform(get("/api/v1/scan").param("code", code)
                .with(TestUsers.withPermissions(Permission.STOCK_READ))).andReturn().getResponse();
        if (expected != null) {
            assertThat(json.readTree(answer.getContentAsByteArray()).path("product").path("id").asLong())
                    .isEqualTo(expected);
        }
        return answer.getStatus();
    }

    @Test // FM-QR-7: labels of products and of stock entries lead to the product, unless it was deleted since
    void labelsOfGrocy_leadToTheProduct() throws Exception {
        basicUnits();
        long foreign = create("Mehl", "Gramm");
        grocy.product(7, "A", GRAM);
        grocy.product(8, "Mehl", GRAM);
        update();
        StoredProduct product = product("A");

        assertThat(scanned("grcy:p:7", product.id())).isEqualTo(200);
        assertThat(scanned("grcy:p:7:x5f3a1b2c4d5e", product.id())).isEqualTo(200);
        assertThat(scanned("grcy:p:8", foreign)).isEqualTo(200);
        assertThat(scanned("grcy:p:9", null)).isEqualTo(404);
        productService.delete(product.id(), product.version());
        assertThat(scanned("grcy:p:7", null)).isEqualTo(404);
        assertThat(grocyNumbers.productId(8)).hasValue(foreign);
        assertThat(grocyNumbers.productId(7)).isEmpty(); // its mapping is still there
        assertThat(mappingOf(ImportEntity.PRODUCT, 7).getInternalId()).isEqualTo(product.id());
    }

    @Test // FM-IMP-1: more products than are read at once
    void manyProducts_areFoundAgain() throws Exception {
        basicUnits();
        for (int id = 1; id <= 501; id++) {
            grocy.product(id, "P" + id, GRAM);
        }
        productConversion(1001, 501, PACK, GRAM, "7");
        assertThat(counts(update(), ImportEntity.PRODUCT)).isEqualTo("501 501 0 0 0 0");
        requireSecondImportChangesNothing();
        assertThat(names()).hasSize(501).doesNotHaveDuplicates();
    }

    // --- Statements (Q-NF-1) ----------------------------------------------------------------------------------------

    private void products(int from, int number) {
        for (int id = from; id < from + number; id++) {
            ObjectNode row = grocy.product(id, "P" + id, GRAM).put("location_id", 1 + id % 3)
                    .put("shopping_location_id", 1 + id % 3);
            if (id > from) {
                row.put(PARENT, from);
            }
        }
    }

    @Test // Q-NF-1, FM-P-7: the references of all products are found together, however many there are
    void products_needNoStatementsOfTheirOwn() throws Exception {
        basicUnits();
        for (int id = 1; id <= 3; id++) {
            locations.create(new LocationDraft("L" + id, null, LocationType.NORMAL, true));
            grocy.add(LOCATIONS, id, "{\"name\":\"L" + id + "\",\"active\":1,\"is_freezer\":1}");
            grocy.add(STORES, id, "{\"name\":\"S" + id + "\",\"active\":1}");
        }
        update();
        products(1000, FEW);
        long few = statementsOfRun(ImportBehaviour.UPDATE, Map.of());
        long fewAgain = statementsOfRun(ImportBehaviour.UPDATE, Map.of());
        LoggerFactory.getLogger(getClass()).info("Statements of a run that changes nothing: {}", fewAgain);
        // 66, and a few more when a block of ids is used up; counting the uses of the gram would take 7 more
        assertThat(fewAgain).as("nothing changed").isLessThanOrEqualTo(69);
        grocy.clear(PRODUCTS);
        products(2000, MANY);

        long many = statementsOfRun(ImportBehaviour.UPDATE, Map.of());

        // writes go in batches and ids come in blocks of 50; 100 products more
        assertThat(many - few).isLessThanOrEqualTo(12);
        assertThat(statementsOfRun(ImportBehaviour.UPDATE, Map.of()) - fewAgain).as("nothing changed")
                .isLessThanOrEqualTo(4);
        for (int id = 2000; id < 2000 + MANY; id++) {
            grocy.row(PRODUCTS, id).put("min_stock_amount", 3);
        }
        assertThat(statementsOfRun(ImportBehaviour.UPDATE, Map.of()) - fewAgain).as("all changed")
                .isLessThanOrEqualTo(30);
        assertThat(storedProducts()).filteredOn(product -> product.draft().amounts().minStockAmount() != null)
                .hasSize(MANY);
    }

    /** With a conversion each; the first of these numbers is the one of the first conversion as well. */
    private long statementsWithConversions(int from, int number) throws Exception {
        grocy.clear(PRODUCTS);
        grocy.clear(CONVERSIONS);
        for (int id = from; id < from + number; id++) {
            grocy.product(id, "P" + id, GRAM);
            productConversion(id, id, PACK, GRAM, "3");
        }
        return statementsOfRun(ImportBehaviour.UPDATE, Map.of());
    }

    @Test // Q-NF-1, FM-U-1: no statement of its own for a conversion, new or changed, of a new or an old product
    void conversions_needNoStatementsOfTheirOwn() throws Exception {
        basicUnits();
        update();
        long five = statementsWithConversions(1000, 5);
        long fifty = statementsWithConversions(2000, 50);
        long fiveHundred = statementsWithConversions(3000, 500);
        assertThat(productConversions()).hasSize(555);
        for (int id = 3000; id < 3500; id++) {
            grocy.row(CONVERSIONS, id).put("factor", 4);
            productConversion(10_000 + id, id, PACK, KILO, "2");
        }
        long changed = statementsOfRun(ImportBehaviour.UPDATE, Map.of());
        assertThat(productConversions()).hasSize(1055).filteredOn(view -> view.version() == 1).hasSize(500);
        String all = five + " / " + fifty + " / " + fiveHundred + ", changed and added " + changed;
        LoggerFactory.getLogger(getClass()).info("Statements with a conversion per product: {}", all);

        // ids come in blocks of 50: 2 x 10 more for products and conversions, mappings and batches as many again
        assertThat(fifty - five).as(all).isLessThanOrEqualTo(15);
        assertThat(fiveHundred - five).as(all).isLessThanOrEqualTo(90);
        assertThat(changed - five).as(all).isLessThanOrEqualTo(90);
    }

    private long statementsOfChanges(int from, int number, int value) {
        for (int id = from; id < from + number; id++) {
            grocy.row(PRODUCTS, id).put("min_stock_amount", value);
            grocy.row(CONVERSIONS, id).put("factor", value);
        }
        return statementsOfRun(ImportBehaviour.UPDATE, Map.of());
    }

    @Test // Q-NF-1, FM-P-7: nor for a product that changes together with its conversion, also beside a refused one
    void changedProductsWithChangedConversions_needNoStatementsOfTheirOwn() throws Exception {
        basicUnits();
        grocy.add(LOCATIONS, 1, "{\"name\":\"L\",\"active\":1,\"is_freezer\":0}");
        update();
        List<Long> changed = new ArrayList<>();
        for (int number : new int[] {5, 50, 500}) {
            statementsWithConversions(number * 1000, number);
            changed.add(statementsOfChanges(number * 1000, number, 5));
            assertThat(productConversions()).filteredOn(view -> view.version() == 1)
                    .hasSizeGreaterThanOrEqualTo(number);
        }
        int first = 500_000;
        grocy.row(PRODUCTS, first).put("location_id", 1);
        update();
        try {
            buy("P" + first);
            grocy.row(PRODUCTS, first).put("qu_id_stock", PIECE); // no way from g
            long besideRefused = statementsOfChanges(first, 500, 6);
            assertThat(storedProducts()).filteredOn(product -> product.draft().amounts().minStockAmount()
                    .compareTo(new BigDecimal("6")) == 0).hasSize(499);
            String all = changed + ", beside a refused one " + besideRefused;
            LoggerFactory.getLogger(getClass()).info("Statements, product and conversion changed: {}", all);

            assertThat(changed.get(1) - changed.get(0)).as(all).isLessThanOrEqualTo(15);
            assertThat(changed.get(2) - changed.get(0)).as(all).isLessThanOrEqualTo(60);
            assertThat(besideRefused).as(all).isLessThanOrEqualTo(2 * changed.get(2)); // the stage is done twice
        } finally {
            deleteStock();
        }
    }
}
