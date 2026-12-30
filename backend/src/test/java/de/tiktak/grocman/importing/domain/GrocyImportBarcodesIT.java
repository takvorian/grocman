package de.tiktak.grocman.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.domain.BarcodeDraft;
import de.tiktak.grocman.masterdata.domain.BarcodeSync;
import de.tiktak.grocman.masterdata.domain.ConversionFilter;
import de.tiktak.grocman.masterdata.domain.ConversionScope;
import de.tiktak.grocman.masterdata.domain.ConversionView;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.StoreDraft;
import de.tiktak.grocman.masterdata.domain.StoredBarcode;
import de.tiktak.grocman.masterdata.domain.StoredProduct;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.AopTestUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** The import of the barcodes from Grocy (FM-IMP-1, FM-IMP-3, FM-P-4, D40, D62). */
class GrocyImportBarcodesIT extends ImportTestBase {

    private static final int FEW = 5;
    private static final int MANY = 105;
    private static final String CODE = "barcode";
    private static final ImportEntity ENTITY = ImportEntity.BARCODE;

    // --- What the tests look at -------------------------------------------------------------------------------------

    private List<StoredBarcode> storedBarcodes() {
        return read(barcodeSync::findAll);
    }

    private StoredBarcode barcode(String code) {
        return storedBarcodes().stream().filter(barcode -> barcode.draft().barcode().equals(code)).findFirst()
                .orElseThrow(() -> new AssertionError(code));
    }

    /** Product, code, content and note of every barcode. */
    private List<String> texts() {
        Map<Long, String> products = storedProducts().stream()
                .collect(Collectors.toMap(StoredProduct::id, product -> product.draft().name()));
        Map<Long, String> unitNames = allUnits().stream().collect(Collectors.toMap(view -> view.id(),
                view -> view.name()));
        return storedBarcodes().stream().map(barcode -> products.get(barcode.productId()) + ": "
                + barcode.draft().barcode() + content(barcode.draft(), unitNames)).toList();
    }

    private static String content(BarcodeDraft draft, Map<Long, String> unitNames) {
        return draft.amount() == null ? "" : " = " + draft.amount().stripTrailingZeros().toPlainString() + " "
                + unitNames.get(draft.unitId());
    }

    private List<ConversionView> barcodeConversions() {
        return MasterRecords.all(page -> conversions.list(
                new ConversionFilter(null, ConversionScope.BARCODE, null, null), page));
    }

    private List<String> conversionTexts() {
        return barcodeConversions().stream().map(view -> "1 " + view.fromUnit().name() + " = "
                + view.factor().stripTrailingZeros().toPlainString() + " " + view.toUnit().name()).toList();
    }

    /** With versions, so an unchanged one was not even saved. */
    private List<Object> everything() {
        List<Object> all = new ArrayList<>(List.of(storedProducts(), storedBarcodes(), barcodeConversions()));
        storedBarcodes().forEach(barcode -> all.add(barcodeService.get(barcode.productId(), barcode.id())));
        all.add(MasterRecords.all(page -> conversions.list(
                new ConversionFilter(null, ConversionScope.PRODUCT, null, null), page)));
        return all;
    }

    private void requireSecondImportChangesNothing() throws Exception {
        List<Object> before = everything();
        long mapped = mappings.count();
        assertThat(counts(update(), ENTITY)).matches("(\\d+) 0 0 \\d+ \\d+ 0");
        assertThat(everything()).isEqualTo(before);
        assertThat(mappings.count()).isEqualTo(mapped);
    }

    /** @param unit {@code null}: Grocy says none */
    private ObjectNode barcode(long id, long product, String code, @Nullable String amount, @Nullable Long unit) {
        grocy.add(BARCODES, id, json.writeValueAsString(Map.of("product_id", product, CODE, code)));
        ObjectNode row = grocy.row(BARCODES, id);
        row.put("amount", amount == null ? null : new BigDecimal(amount));
        row.put("qu_id", unit);
        row.putNull("shopping_location_id");
        row.putNull("last_price");
        row.putNull("note");
        return row;
    }

    private static ProductLinks boughtIn(ProductLinks links, @Nullable Long purchaseUnit) {
        return new ProductLinks(links.productGroupId(), links.parentProductId(), links.stockUnitId(), purchaseUnit,
                links.consumeUnitId(), links.defaultContainerTypeId(), links.defaultLocationId(),
                links.consumeLocationId(), links.defaultStoreId());
    }

    // --- The recorded household -------------------------------------------------------------------------------------

    private Map<String, String> householdAnswers() throws Exception {
        Map<String, String> answers = proposals();
        answers.put("PRODUCT_CONVERSION:9:CONVERSION_OF_ONE", "TAKE");
        return answers;
    }

    @Test // FM-IMP-1, FM-P-4: the preview counts them and says once how many contents are not taken over
    void preview_ofTheHousehold() throws Exception {
        JsonNode preview = preview(ImportBehaviour.UPDATE);

        assertThat(preview.path("stages").get(2).path("stage").asString()).isEqualTo("BARCODES");
        assertThat(counts(preview, ENTITY)).isEqualTo("13 12 0 0 1 0");
        assertThat(preview.path("hints").valueStream().filter(hint -> hint.path("entity").asString("")
                .equals("BARCODE")).map(hint -> hint.path("code").asString() + hint.path("arguments")))
                .contains("BARCODE_CONTENT_DIFFERS_COUNT[\"2\"]", "BARCODE_PRICES_LEFT_OUT[\"3\"]")
                .noneMatch(hint -> hint.startsWith("BARCODE_CONTENT_DIFFERS["));
        assertThat(storedBarcodes()).isEmpty();
        assertThat(mappings.count()).isZero();
    }

    @Test // FM-IMP-1, FM-IMP-3, FM-P-4, D40, FM-PR-5: the household twice, without duplicates or changes
    void household_importedTwice() throws Exception {
        JsonNode first = imported(ImportBehaviour.UPDATE, householdAnswers());

        assertThat(counts(first, ENTITY)).isEqualTo("13 12 0 0 1 0");
        assertThat(texts()).containsExactly("Tomaten, gehackt: 2000000000015 = 1 Dose",
                "Tomaten, gehackt: 2000000000022 = 3 Dose", "Tomaten, gehackt: 20000004",
                "Weizenmehl: 2000000000039 = 1 Packung", "Weizenmehl: 2000000000046",
                "Milch: 2000000000053 = 1 Liter", "Apfelsaft: 2000000000060 = 1 Kasten", "Apfelsaft: 2000000000077",
                "Zwiebeln \"rot\": MARKT-Zwiebel1", "Baked beans: 200000000004 = 1 Dose",
                "Spaghetti: 2000000000084 = 500 Gramm", "Erdbeerjoghurt: 2000000000091 = 1 Stück");
        assertThat(barcode("2000000000022").draft().note()).isEqualTo("Dreierpack");
        assertThat(barcode("2000000000022").draft().storeId()).isEqualTo(allStores().stream()
                .filter(store -> store.name().equals("Supermarkt am Beispielplatz")).findFirst().orElseThrow().id());
        assertThat(storedBarcodes()).allMatch(barcode -> barcode.draft().lastPrice() == null);
        assertThat(said(first, "BARCODE_PRICES_LEFT_OUT")).singleElement().asString().endsWith(": 3.");
        assertThat(said(first, "BARCODE_CONTENT_DIFFERS")).hasSize(2).last().asString()
                .startsWith("8: Taken over without content: in Grocy it stands for 1 Flasche, but one package of "
                        + "this product (Kasten) is 6 Flasche.");
        assertThat(conversionTexts()).containsExactly("1 Packung = 1 Liter");
        assertThat(said(first, "BARCODE_REPEATED")).singleElement().asString().startsWith("13: ")
                .contains("2000000000091 (No. 12 in Grocy)");

        requireSecondImportChangesNothing();
        List<Object> before = everything();
        assertThat(counts(imported(ImportBehaviour.SKIP, Map.of()), ENTITY)).isEqualTo("13 0 0 0 13 0");
        assertThat(everything()).isEqualTo(before);
    }

    // --- Which barcode is which -------------------------------------------------------------------------------------

    @Test // FM-IMP-1, D84 f: what GrocMan had stays as it is, and its products get nothing
    void productsOfGrocMan_getNoBarcodes() throws Exception {
        basicUnits();
        long mine = create("Mehl", "Gramm");
        BarcodeDraft own = new BarcodeDraft("abc-1", null, null, null, new BigDecimal("1.5"), "mine");
        long id = barcodeService.create(mine, own).id();
        grocy.product(1, "Mehl", GRAM);
        barcode(11, 1, "ABC-1", "2", PACK).put("note", "theirs");
        barcode(12, 1, "4006381333931", null, null);
        barcode(13, 1, "4006381333932", null, null);
        barcode(14, 99, "4006381333933", null, null);
        barcode(15, 99, "4006381333934", null, null);
        List<Object> before = everything();

        assertThat(counts(preview(ImportBehaviour.UPDATE), ENTITY)).isEqualTo("5 0 0 1 4 0");
        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("5 0 0 1 4 0");
        assertThat(everything()).isEqualTo(before);
        assertThat(mappingOf(ENTITY, 11)).satisfies(mapping -> {
            assertThat(mapping.getInternalId()).isEqualTo(id);
            assertThat(mapping.isRecordCreated()).isFalse();
        });
        assertThat(said(run, "RECOGNISED")).contains(
                "11: GrocMan already had \"abc-1\"; it stays as it is.");
        assertThat(said(run, "BARCODES_OF_OTHER_PRODUCT")).containsExactly("12: GrocMan already had this product, "
                + "so the import adds no barcodes to it. Left out: 2.");
        assertThat(said(run, "BARCODES_WITHOUT_PRODUCT")).containsExactly("14: Left out: product No. 99 no longer "
                + "exists in Grocy or was not taken over. Barcodes: 2.");
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-1: a barcode the user added to an imported product is recognised, and never changed
    void barcodeOfTheUser_atAnImportedProduct() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        update();
        barcodeService.create(product("A").id(), new BarcodeDraft("X1", null, null, null, null, null));
        barcode(11, 1, "x1", null, null).put("note", "n");
        barcode(12, 1, "x2", null, null);

        assertThat(counts(update(), ENTITY)).isEqualTo("2 1 0 1 0 0");
        assertThat(texts()).containsExactly("A: X1", "A: x2");
        assertThat(barcode("X1").draft().note()).isNull();
        assertThat(mappingOf(ENTITY, 11).isRecordCreated()).isFalse();
        grocy.row(BARCODES, 11).put(CODE, "x3");
        assertThat(counts(update(), ENTITY)).isEqualTo("2 0 0 2 0 0");
        assertThat(counts(imported(ImportBehaviour.SKIP, Map.of()), ENTITY)).isEqualTo("2 0 0 1 1 0");
    }

    @Test // FM-P-4: a code belongs to one product
    void codeOfAnotherProduct_isLeftOut() throws Exception {
        basicUnits();
        long mine = create("Mine", "Gramm");
        barcodeService.create(mine, new BarcodeDraft("4006381333931", null, null, null, null, null));
        grocy.product(1, "A", GRAM);
        grocy.product(2, "B", GRAM);
        barcode(11, 1, "04006381333931", null, null);
        barcode(12, 1, "x1", null, null);
        barcode(13, 1, "X1", null, null);
        barcode(14, 2, "X1", null, null);

        assertThat(counts(preview(ImportBehaviour.UPDATE), ENTITY)).isEqualTo("4 1 0 0 3 0");
        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("4 1 0 0 3 0");
        assertThat(texts()).containsExactly("Mine: 4006381333931", "A: x1");
        assertThat(said(run, "BARCODE_TAKEN")).containsExactly(
                "11: Left out: in GrocMan this barcode already belongs to \"Mine\".");
        assertThat(said(run, "BARCODE_REPEATED")).containsExactly(
                "13: Left out: for GrocMan this is the same barcode as x1 (No. 12 in Grocy) of \"A\".",
                "14: Left out: for GrocMan this is the same barcode as x1 (No. 12 in Grocy) of \"A\".");
        assertThat(log(run.path("id").asLong(), "en").valueStream()
                .filter(message -> message.path("externalId").asString("").equals("14"))
                .map(message -> message.path("recordName").asString())).containsExactly("B: X1");
        requireSecondImportChangesNothing();
    }

    @Test // FM-P-4: a code changed in Grocy to one that is taken; the barcode keeps its code, which nobody else gets
    void changedCode_thatIsTaken_isLeftOut() throws Exception {
        basicUnits();
        create("Mine", "Gramm");
        grocy.product(1, "A", GRAM);
        barcode(11, 1, "a1", null, null);
        barcode(12, 1, "a2", null, null);
        update();
        barcodeService.create(product("Mine").id(), new BarcodeDraft("taken", null, null, null, null, null));
        grocy.row(BARCODES, 11).put(CODE, "taken");
        grocy.row(BARCODES, 12).put(CODE, "a1");
        barcode(13, 1, "a2", null, null);

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("3 0 0 0 3 0");
        assertThat(texts()).containsExactly("A: a1", "A: a2", "Mine: taken");
        assertThat(said(run, "BARCODE_REPEATED")).containsExactly( // each with the code the other one keeps
                "12: Left out: for GrocMan this is the same barcode as a1 (No. 11 in Grocy) of \"A\".",
                "13: Left out: for GrocMan this is the same barcode as a2 (No. 12 in Grocy) of \"A\".");
    }

    @Test // FM-P-4, FM-IMP-3: codes that change places in one run, and one that becomes free
    void codes_canBeSwapped() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        grocy.product(2, "B", GRAM);
        barcode(11, 1, "a1", null, null);
        barcode(12, 2, "b1", null, null);
        barcode(13, 1, "c1", null, null);
        update();
        grocy.row(BARCODES, 11).put(CODE, "b1");
        grocy.row(BARCODES, 12).put(CODE, "a1");
        grocy.row(BARCODES, 13).put(CODE, "C2");
        barcode(14, 2, "c1", null, null);

        assertThat(counts(update(), ENTITY)).isEqualTo("4 1 3 0 0 0");

        assertThat(texts()).containsExactly("A: b1", "B: a1", "A: C2", "B: c1");
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-1, FM-P-4: a barcode stays with its product; moved in Grocy it is another one
    void barcodeMovedToAnotherProduct() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        grocy.product(2, "B", GRAM);
        barcode(11, 1, "a1", null, null);
        update();
        grocy.row(BARCODES, 11).put("product_id", 2);

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("1 0 0 0 1 0");
        assertThat(said(run, "BARCODE_TAKEN")).singleElement().asString().endsWith("belongs to \"A\".");
        barcodeService.delete(product("A").id(), barcode("a1").id(), barcode("a1").version());
        assertThat(counts(update(), ENTITY)).isEqualTo("1 1 0 0 0 0");
        assertThat(texts()).containsExactly("B: a1");
        assertThat(mappings.findBySourceAndEntity(ImportSource.GROCY, ENTITY)).singleElement()
                .satisfies(mapping -> assertThat(mapping.getInternalId()).isEqualTo(barcode("a1").id()));
        requireSecondImportChangesNothing();
    }

    @Test // FM-P-4: what GrocMan does not accept is named, shortened and without control characters
    void unusableCodes_areLeftOut() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        barcode(11, 1, "gr\u00fcn", null, null);
        barcode(12, 1, "grcy:p:5", null, null);
        barcode(13, 1, "a/\u0007b" + "9".repeat(200), null, null);
        barcode(14, 1, "", null, null);
        barcode(15, 1, " 40 1 ", null, null);

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("5 1 0 0 4 0");
        assertThat(texts()).containsExactly("A: 401");
        assertThat(said(run, "BARCODE_NOT_USABLE")).hasSize(4).allMatch(text -> text.contains(
                "Left out: GrocMan does not accept this barcode. "));
        assertThat(log(run.path("id").asLong(), "en").valueStream()
                .filter(message -> message.path("externalId").asString("").equals("13"))
                .map(message -> message.path("recordName").asString()))
                .singleElement().asString().startsWith("A: a/").doesNotContain("\u0007").hasSizeLessThan(100);
    }

    @Test // Q-SEC-9: a text that holds the key of Grocy is not stored
    void barcodeWithTheKey_isLeftOut() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        barcode(11, 1, "a1", null, null).put("note", "see " + FakeGrocy.KEY);

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("1 0 0 0 1 0");
        assertThat(codes(run)).contains("KEY_IN_TEXT");
        assertThat(storedBarcodes()).isEmpty();
    }

    // --- Content (FM-P-4, D40) --------------------------------------------------------------------------------------

    /**
     * What GrocMan makes of a content, with the conversion of the barcode that comes of it. Product A is stocked in
     * Gramm.
     *
     * @param product {@code gram} without a package; {@code gramOfPack} likewise, but it converts a "Packung" of 500 g;
     *     {@code pack} bought in packs of 500 g; {@code open} bought in packs of unknown content; {@code third} bought
     *     in packs of 333.333333 g; {@code whole} stocked and bought in packs
     */
    @ParameterizedTest(name = "{0}: {1} of unit {2}") // FM-P-4, D40, FM-IMP-3
    @CsvSource(nullValues = "-", value = {
        // case 1: no content
        "gram,-,1,-,-,-", "pack,-,1,-,-,-", "gram,0,1,-,-,VALUE_NOT_USABLE", "gram,-1,1,-,-,VALUE_NOT_USABLE",
        "gram,0.00004,1,-,-,VALUE_NOT_USABLE", "gram,123456789012,1,-,-,VALUE_NOT_USABLE",
        // case 2: no package, or the content is in the unit of the package
        "gram,500,1,500 Gramm,-,-", "gram,500,-,500 Gramm,-,-", "gram,0.5,4,0.5 Kilogramm,-,-",
        "gramOfPack,1,2,1 Packung,-,-", "whole,1,2,1 Packung,-,-", "whole,12,2,12 Packung,-,-",
        "pack,1,2,1 Packung,-,-", "pack,12,2,12 Packung,-,-", "gram,3,3,3 St\u00fcck,-,BARCODE_UNIT_NOT_CONVERTIBLE",
        "open,1,2,1 Packung,-,BARCODE_UNIT_NOT_CONVERTIBLE",
        // case 3a: the product does not know
        "open,400,1,400 Gramm,1 Packung = 400 Gramm,-", "open,0.4,4,0.4 Kilogramm,1 Packung = 0.4 Kilogramm,-",
        "pack,6,3,6 St\u00fcck,1 Packung = 6 St\u00fcck,-", "open,400,-,400 Gramm,1 Packung = 400 Gramm,-",
        // case 3b: the product says the same
        "pack,500,1,500 Gramm,1 Packung = 500 Gramm,-", "pack,0.5,4,0.5 Kilogramm,1 Packung = 0.5 Kilogramm,-",
        "pack,500.00000000001,1,500 Gramm,1 Packung = 500 Gramm,-",
        // case 3c: the product says something else
        "pack,250,1,-,-,BARCODE_CONTENT_DIFFERS", "pack,0.25,4,-,-,BARCODE_CONTENT_DIFFERS",
        "third,333.3333,1,-,-,BARCODE_CONTENT_DIFFERS",
        // rounding, and a unit that is not there
        "gram,0.30000000000000004,1,0.3 Gramm,-,-", "gram,0.12345,1,0.1235 Gramm,-,AMOUNT_ROUNDED",
        "gram,1,77,-,-,REFERENCE_MISSING"})
    void content(String product, @Nullable String amount, @Nullable Long unit, @Nullable String expected,
            @Nullable String conversion, @Nullable String message) throws Exception {
        basicUnits();
        conversion(1, KILO, GRAM, "1000");
        grocy.product(1, "A", "whole".equals(product) ? PACK : GRAM).put("qu_id_purchase",
                product.startsWith("gram") ? GRAM : PACK);
        if (List.of("pack", "gramOfPack", "third").contains(product)) {
            productConversion(11, 1, PACK, GRAM, "third".equals(product) ? "333.333333" : "500");
        }
        barcode(21, 1, "x1", amount, unit);

        assertThat(counts(preview(ImportBehaviour.UPDATE), ENTITY)).isEqualTo("1 1 0 0 0 0");
        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("1 1 0 0 0 0");
        assertThat(texts()).containsExactly("A: x1" + (expected == null ? "" : " = " + expected));
        assertThat(conversionTexts()).containsExactlyElementsOf(conversion == null ? List.of() : List.of(conversion));
        assertThat(log(run.path("id").asLong(), "en").valueStream()
                .filter(notice -> notice.path("externalId").asString("").equals("21"))
                .map(notice -> notice.path("code").asString()))
                .containsExactlyElementsOf(message == null ? List.of() : List.of(message));
        requireSecondImportChangesNothing();
    }

    @Test // FM-P-4: a household like most: contents, notes and stores at once, of all kinds of products
    void commonBarcodes_keepEverything() throws Exception {
        basicUnits();
        grocy.add(STORES, 1, "{\"name\":\"S\",\"active\":1}");
        grocy.product(1, "Mehl", GRAM);
        grocy.product(2, "Reis", GRAM);
        grocy.product(3, "Dosen", PACK);
        productConversion(11, 2, PACK, GRAM, "500");
        barcode(21, 1, "a1", "500", GRAM).put("shopping_location_id", 1).put("note", "Marke A, 500 g");
        barcode(22, 2, "b1", "1", PACK).put("shopping_location_id", 1).put("note", "Marke B");
        barcode(23, 3, "c1", "1", PACK).put("note", "einzeln");
        barcode(24, 3, "c12", "12", PACK).put("shopping_location_id", 1).put("note", "Tray");

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("4 4 0 0 0 0");
        assertThat(log(run.path("id").asLong(), "en").valueStream()
                .filter(message -> message.path("entity").asString("").equals("BARCODE"))).isEmpty();
        assertThat(texts()).containsExactly("Mehl: a1 = 500 Gramm", "Reis: b1 = 1 Packung", "Dosen: c1 = 1 Packung",
                "Dosen: c12 = 12 Packung");
        assertThat(storedBarcodes()).extracting(barcode -> barcode.draft().note())
                .containsExactly("Marke A, 500 g", "Marke B", "einzeln", "Tray");
        long store = allStores().getFirst().id();
        assertThat(storedBarcodes()).extracting(barcode -> barcode.draft().storeId())
                .containsExactly(store, store, null, store);
        assertThat(barcodeConversions()).isEmpty();
        requireSecondImportChangesNothing();
    }

    @Test // FM-U-3, FM-P-4: the conversion of the parent says what a package of the child is
    void contentKnownThroughTheParent() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        grocy.product(2, "B", GRAM).put("qu_id_purchase", PACK).put("parent_product_id", 1);
        productConversion(11, 1, PACK, GRAM, "500");
        barcode(21, 2, "b1", "250", GRAM);

        update();

        assertThat(texts()).containsExactly("B: b1");
        assertThat(barcodeConversions()).isEmpty();
        grocy.row(BARCODES, 21).put("amount", 500);
        update();
        assertThat(texts()).containsExactly("B: b1 = 500 Gramm");
    }

    @Test // FM-IMP-3, FM-P-4: the words of the warning, in German
    void differingContent_isExplained() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM).put("qu_id_purchase", PACK);
        productConversion(11, 1, PACK, GRAM, "500");
        barcode(21, 1, "x1", "250.5", GRAM);

        JsonNode message = log(update().path("id").asLong(), "de").valueStream()
                .filter(notice -> notice.path("code").asString().equals("BARCODE_CONTENT_DIFFERS")).findFirst()
                .orElseThrow();

        assertThat(message.path("recordName").asString()).isEqualTo("A: x1");
        assertThat(message.path("text").asString()).startsWith("Ohne Inhalt \u00fcbernommen: In Grocy steht er "
                + "f\u00fcr 250,5 Gramm, eine Packung dieses Produkts (Packung) ist aber 500 Gramm.");
    }

    // --- Store and note ---------------------------------------------------------------------------------------------

    @Test // FM-IMP-3: a store that is gone or inactive costs the store, not the barcode
    void stores_missingOrInactive() throws Exception {
        basicUnits();
        grocy.add(STORES, 1, "{\"name\":\"S\",\"active\":1}");
        grocy.product(1, "A", GRAM);
        barcode(11, 1, "a1", null, null).put("shopping_location_id", 1);
        update();
        stores.update(allStores().getFirst().id(), allStores().getFirst().version(),
                new StoreDraft("S", null, "#112233", null, false));
        grocy.row(STORES, 1).put("active", 0);
        barcode(12, 1, "a2", null, null).put("shopping_location_id", 1);
        barcode(13, 1, "a3", null, null).put("shopping_location_id", 9);

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("3 2 0 1 0 0");
        assertThat(barcode("a1").draft().storeId()).isEqualTo(allStores().getFirst().id());
        assertThat(barcode("a2").draft().storeId()).isNull();
        assertThat(barcode("a3").draft().storeId()).isNull();
        assertThat(said(run, "REFERENCE_INACTIVE")).singleElement().asString().startsWith("12: Store ");
        assertThat(said(run, "REFERENCE_MISSING")).singleElement().asString().startsWith("13: Store ");
    }

    @Test // FM-IMP-3: longer than GrocMan stores, or with characters it cannot store
    void notes_areCutAndCleaned() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        barcode(11, 1, "a1", null, null).put("note", "n".repeat(600));
        barcode(12, 1, "a2", null, null).put("note", " x\u0000y ");
        barcode(13, 1, "a3", null, null).put("note", "  ");

        JsonNode run = update();

        assertThat(barcode("a1").draft().note()).matches("n{490,500}");
        assertThat(barcode("a2").draft().note()).isEqualTo("xy");
        assertThat(barcode("a3").draft().note()).isNull();
        assertThat(said(run, "NOTE_SHORTENED")).singleElement().asString().startsWith("11: ");
        assertThat(said(run, "NOTE_CHARACTERS_REMOVED")).singleElement().asString().startsWith("12: ");
        requireSecondImportChangesNothing();
    }

    // --- Again (FM-IMP-1) -------------------------------------------------------------------------------------------

    @Test // FM-IMP-1, FM-PR-5, D62: UPDATE overwrites everything but the price, SKIP nothing
    void changesOfTheUser_areOverwrittenOrKept() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM).put("qu_id_purchase", PACK);
        barcode(11, 1, "a1", "400", GRAM).put("note", "n");
        update();
        StoredBarcode imported = barcode("a1");
        barcodeService.update(imported.productId(), imported.id(), imported.version(), new BarcodeDraft("mine",
                new BigDecimal(7), unit("St\u00fcck").id(), null, new BigDecimal("1.23"), "my note"));
        List<Object> before = everything();

        assertThat(counts(imported(ImportBehaviour.SKIP, Map.of()), ENTITY)).isEqualTo("1 0 0 0 1 0");
        assertThat(everything()).isEqualTo(before);
        assertThat(counts(update(), ENTITY)).isEqualTo("1 0 1 0 0 0");

        assertThat(texts()).containsExactly("A: a1 = 400 Gramm");
        assertThat(barcode("a1")).satisfies(barcode -> {
            assertThat(barcode.id()).isEqualTo(imported.id());
            assertThat(barcode.draft().note()).isEqualTo("n");
            requireAmount(barcode.draft().lastPrice(), "1.23");
        });
        assertThat(barcodeConversions()).singleElement()
                .satisfies(conversion -> requireAmount(conversion.factor(), "400"));
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-1: deleted in GrocMan: again; deleted in Grocy: it stays, and the log says so
    void deletedBarcodes() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        barcode(11, 1, "a1", null, null);
        barcode(12, 1, "a2", null, null);
        update();
        barcodeService.delete(product("A").id(), barcode("a1").id(), barcode("a1").version());
        grocy.remove(BARCODES, 12);

        JsonNode run = imported(ImportBehaviour.SKIP, Map.of());

        assertThat(counts(run, ENTITY)).isEqualTo("1 1 0 0 0 0");
        assertThat(texts()).containsExactlyInAnyOrder("A: a1", "A: a2");
        assertThat(log(run.path("id").asLong(), "en").valueStream()
                .filter(message -> message.path("entity").asString("").equals("BARCODE"))
                .map(message -> message.path("code").asString())).containsExactly("GONE_IN_SOURCE");
        requireSecondImportChangesNothing();
    }

    // --- Failures ---------------------------------------------------------------------------------------------------

    @Test // FM-IMP-2: a barcode the rules of the master data refuse costs only itself
    void refusedBarcode_isAMessage() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        barcode(11, 1, "a1", null, null);
        barcode(12, 1, "a2", null, null);
        BarcodeSync target = AopTestUtils.getUltimateTargetObject(barcodeSync);
        doAnswer(call -> {
            List<BarcodeSync.Entry> entries = call.getArgument(0);
            List<BarcodeSync.Result> saved = new ArrayList<>(target.save(entries.subList(1, 2)));
            saved.addFirst(new BarcodeSync.Result(null,
                    List.of(new FieldViolation("storeId", ErrorCodes.FIELD_REFERENCE_INACTIVE))));
            return saved;
        }).doCallRealMethod().when(target).save(any());

        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(counts(run, ENTITY)).isEqualTo("2 1 0 0 1 0");
        assertThat(texts()).containsExactly("A: a2");
        assertThat(said(run, "BARCODE_REFUSED")).singleElement().asString().startsWith("11: Not taken over. Store: ");
        assertThat(mappings.findBySourceAndEntity(ImportSource.GROCY, ENTITY)).hasSize(1);
    }

    @Test // FM-IMP-2: a product changed after it was read refuses the stage, and nothing of it is saved
    void productChangedMeanwhile_refusesTheStage() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        update();
        barcode(11, 1, "a1", null, null);
        BarcodeSync target = AopTestUtils.getUltimateTargetObject(barcodeSync);
        doAnswer(call -> {
            StoredProduct before = product("A");
            CompletableFuture.runAsync(() -> productService.update(before.id(),
                    before.version(), withLinks(before.draft(), boughtIn(before.draft().links(),
                            unit("Packung").id())))).join();
            return call.callRealMethod();
        }).doCallRealMethod().when(target).findAll();

        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("FAILED");
        assertThat(counts(run, ENTITY)).isEqualTo("1 0 0 0 0 1");
        assertThat(codes(run)).contains("CHANGED_MEANWHILE");
        assertThat(storedBarcodes()).isEmpty();
        assertThat(counts(update(), ENTITY)).isEqualTo("1 1 0 0 0 0");
    }

    // --- Statements (Q-NF-1) ----------------------------------------------------------------------------------------

    private void barcodes(int from, int number, String mark) {
        for (int id = from; id < from + number; id++) {
            barcode(id, 1 + id % 3, mark + id, "2", PIECE).put("shopping_location_id", 1 + id % 3);
        }
    }

    @Test // Q-NF-1: what barcodes refer to is found together, however many there are
    void barcodes_needNoStatementsOfTheirOwn() throws Exception {
        basicUnits();
        for (int id = 1; id <= 3; id++) {
            grocy.add(STORES, id, "{\"name\":\"S" + id + "\",\"active\":1}");
            grocy.product(id, "P" + id, GRAM).put("qu_id_purchase", PACK);
        }
        update();
        barcodes(1000, FEW, "a");
        long few = statementsOfRun(ImportBehaviour.UPDATE, Map.of());
        long fewAgain = statementsOfRun(ImportBehaviour.UPDATE, Map.of());
        grocy.clear(BARCODES);
        barcodes(2000, MANY, "a");

        long many = statementsOfRun(ImportBehaviour.UPDATE, Map.of());

        // writes go in batches and ids come in blocks of 50; 100 barcodes with their conversions and mappings more
        assertThat(many - few).isLessThanOrEqualTo(20);
        assertThat(statementsOfRun(ImportBehaviour.UPDATE, Map.of()) - fewAgain).as("nothing changed")
                .isLessThanOrEqualTo(4);
        grocy.clear(BARCODES);
        barcodes(2000, MANY, "b");
        assertThat(statementsOfRun(ImportBehaviour.UPDATE, Map.of()) - fewAgain).as("all changed")
                .isLessThanOrEqualTo(30);
        assertThat(storedBarcodes()).filteredOn(barcode -> barcode.draft().barcode().startsWith("b")).hasSize(MANY);
    }
}
