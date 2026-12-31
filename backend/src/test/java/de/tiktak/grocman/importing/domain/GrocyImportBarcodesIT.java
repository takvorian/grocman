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
import de.tiktak.grocman.masterdata.domain.UnitDraft;
import de.tiktak.grocman.masterdata.domain.UnitView;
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
import org.junit.jupiter.params.provider.ValueSource;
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
     *     in packs of 333.333333 g; {@code pound} in packs of 453.59237 g; {@code whole} stocked and bought in packs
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
        // the same once both are amounts of the stock, D85 a
        "pound,453.59237,1,453.5924 Gramm,1 Packung = 453.5924 Gramm,AMOUNT_ROUNDED",
        "pound,453.5924,1,453.5924 Gramm,1 Packung = 453.5924 Gramm,-",
        "pound,0.45359237,4,0.4536 Kilogramm,1 Packung = 0.4536 Kilogramm,AMOUNT_ROUNDED",
        "third,333.333333,1,333.3333 Gramm,1 Packung = 333.3333 Gramm,AMOUNT_ROUNDED",
        "third,333.3333,1,333.3333 Gramm,1 Packung = 333.3333 Gramm,-",
        // case 3c: the product says something else
        "pack,250,1,-,-,BARCODE_CONTENT_DIFFERS", "pack,0.25,4,-,-,BARCODE_CONTENT_DIFFERS",
        "pound,453.5925,1,-,-,BARCODE_CONTENT_DIFFERS", "third,333.3334,1,-,-,BARCODE_CONTENT_DIFFERS",
        // rounding, and a unit that is not there
        "gram,0.30000000000000004,1,0.3 Gramm,-,-", "gram,0.12345,1,0.1235 Gramm,-,AMOUNT_ROUNDED",
        "gram,1,77,-,-,REFERENCE_MISSING"})
    void content(String product, @Nullable String amount, @Nullable Long unit, @Nullable String expected,
            @Nullable String conversion, @Nullable String message) throws Exception {
        basicUnits();
        conversion(1, KILO, GRAM, "1000");
        grocy.product(1, "A", "whole".equals(product) ? PACK : GRAM).put("qu_id_purchase",
                product.startsWith("gram") ? GRAM : PACK);
        Map<String, String> packages = Map.of("pack", "500", "gramOfPack", "500", "third", "333.333333", "pound",
                "453.59237");
        if (packages.containsKey(product)) {
            productConversion(11, 1, PACK, GRAM, packages.get(product));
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
        barcode(21, 1, "x1", "250.567891", GRAM);

        JsonNode message = log(update().path("id").asLong(), "de").valueStream()
                .filter(notice -> notice.path("code").asString().equals("BARCODE_CONTENT_DIFFERS")).findFirst()
                .orElseThrow();

        assertThat(message.path("recordName").asString()).isEqualTo("A: x1");
        assertThat(message.path("text").asString()).startsWith("Ohne Inhalt \u00fcbernommen: In Grocy steht er "
                + "f\u00fcr 250,567891 Gramm, eine Packung dieses Produkts (Packung) ist aber 500 Gramm.");
    }

    // --- A content the source does not state (FM-IMP-3) --------------------------------------------------------------

    private void enter(String code, String amount, String unit) {
        StoredBarcode barcode = barcode(code);
        barcodeService.update(barcode.productId(), barcode.id(), barcode.version(), new BarcodeDraft(code,
                new BigDecimal(amount), unit(unit).id(), barcode.draft().storeId(), null, barcode.draft().note()));
    }

    /** What a run says about barcodes: code and arguments. */
    private List<String> saidOfBarcodes(JsonNode run) throws Exception {
        return log(run.path("id").asLong(), "en").valueStream()
                .filter(message -> message.path("entity").asString("").equals("BARCODE"))
                .map(message -> message.path("code").asString() + ": " + message.path("text").asString()).toList();
    }

    private static String kept(int number) {
        return "BARCODE_CONTENTS_KEPT: Barcodes that keep the content they have in GrocMan, because the import takes "
                + "over none from Grocy for them: " + number + ".";
    }

    /** Case 3c with the warning that sends the user to the barcode, case 1, case 4 and a unit that is not there. */
    @ParameterizedTest // FM-IMP-3, FM-P-4: what the user entered because Grocy could not say it stays
    @CsvSource(nullValues = "-", value = {"250,1,BARCODE_CONTENT_DIFFERS", "-,1,-", "0,1,VALUE_NOT_USABLE",
        "-1,1,VALUE_NOT_USABLE", "250,77,REFERENCE_MISSING"})
    void enteredContent_staysWhereGrocyStatesNone(@Nullable String amount, long unit, @Nullable String warning)
            throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM).put("qu_id_purchase", PACK);
        productConversion(11, 1, PACK, GRAM, "500");
        barcode(21, 1, "x1", amount, unit);
        for (int time = 1; time <= 2; time++) {
            assertThat(saidOfBarcodes(update()).stream().map(said -> said.substring(0, said.indexOf(':'))))
                    .as("said until it has a content")
                    .containsExactlyElementsOf(warning == null ? List.of() : List.of(warning));
            assertThat(texts()).containsExactly("A: x1");
        }
        enter("x1", "250", "Gramm");
        List<Object> before = everything();

        assertThat(codesOf(preview(ImportBehaviour.UPDATE).path("hints"))).contains("BARCODE_CONTENTS_KEPT")
                .doesNotContain("BARCODE_CONTENT_DIFFERS_COUNT", "VALUE_NOT_USABLE", "REFERENCE_MISSING");
        for (int time = 1; time <= 2; time++) {
            JsonNode run = update();
            assertThat(run.path("status").asString()).isEqualTo("COMPLETED");
            assertThat(counts(run, ENTITY)).isEqualTo("1 0 0 1 0 0");
            assertThat(saidOfBarcodes(run)).containsExactly(kept(1));
            assertThat(everything()).as("versions included").isEqualTo(before);
        }
        assertThat(conversionTexts()).containsExactly("1 Packung = 250 Gramm");
        grocy.row(BARCODES, 21).put("note", "from Grocy");
        assertThat(counts(update(), ENTITY)).isEqualTo("1 0 1 0 0 0");
        assertThat(barcode("x1").draft().note()).isEqualTo("from Grocy");
        assertThat(texts()).as("another change leaves it, too").containsExactly("A: x1 = 250 Gramm");
        assertThat(conversionTexts()).containsExactly("1 Packung = 250 Gramm");
    }

    @Test // FM-IMP-3, FM-P-4: 3a becomes 3c: what an import brought earlier stays, without a warning
    void importedContent_staysWhenTheProductContradictsItLater() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM).put("qu_id_purchase", PACK);
        barcode(21, 1, "x1", "400", GRAM);
        assertThat(saidOfBarcodes(update())).isEmpty();
        StoredBarcode imported = barcode("x1");
        productConversion(11, 1, PACK, GRAM, "500");

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("1 0 0 1 0 0");
        assertThat(saidOfBarcodes(run)).containsExactly(kept(1));
        assertThat(barcode("x1")).isEqualTo(imported);
        assertThat(conversionTexts()).containsExactly("1 Packung = 400 Gramm");
        grocy.row(BARCODES, 21).putNull("amount");
        assertThat(saidOfBarcodes(update())).as("removed in Grocy").containsExactly(kept(1));
        assertThat(barcode("x1")).isEqualTo(imported);
    }

    @Test // FM-IMP-3: where Grocy states a usable content, it wins under UPDATE and only there
    void enteredContent_isReplacedByAUsableOne() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM).put("qu_id_purchase", PACK);
        productConversion(11, 1, PACK, GRAM, "500");
        barcode(21, 1, "x1", "500", GRAM);
        update();
        enter("x1", "250", "Gramm");
        List<Object> before = everything();

        assertThat(saidOfBarcodes(imported(ImportBehaviour.SKIP, Map.of()))).isEmpty();
        assertThat(everything()).isEqualTo(before);
        assertThat(saidOfBarcodes(update())).isEmpty();
        assertThat(texts()).containsExactly("A: x1 = 500 Gramm");
        assertThat(conversionTexts()).containsExactly("1 Packung = 500 Gramm");
    }

    private void deactivate(String name) {
        UnitView view = unit(name);
        units.update(view.id(), view.version(), new UnitDraft(view.name(), view.namePlural(), view.abbreviation(),
                view.kind(), view.decimals(), view.description(), false));
    }

    @Test // FM-IMP-3, FM-U-1: a content in a unit nobody may choose any more is none that can be taken over
    void contentInAnInactiveUnit_doesNotReplaceTheEnteredOne() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM).put("qu_id_purchase", PACK);
        barcode(21, 1, "x1", "2", KILO);
        update();
        enter("x1", "250", "Gramm");
        deactivate("Kilogramm");
        List<Object> before = everything();

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("1 0 0 1 0 0");
        assertThat(saidOfBarcodes(run)).containsExactly(kept(1));
        assertThat(everything()).isEqualTo(before);
    }

    @Test // FM-IMP-3, FM-U-1: the inactive unit a barcode has already may stay, so there is nothing to say
    void contentAlreadyInTheInactiveUnit_stays() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM).put("qu_id_purchase", PACK);
        barcode(21, 1, "x1", "2", KILO);
        update();
        deactivate("Kilogramm");
        List<Object> before = everything();

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("1 0 0 1 0 0");
        assertThat(saidOfBarcodes(run)).isEmpty();
        assertThat(everything()).isEqualTo(before);
        assertThat(conversionTexts()).containsExactly("1 Packung = 2 Kilogramm");
    }

    @Test // FM-IMP-3: something unreadable is not the same as nothing: it empties nothing, and it is said
    void unreadableValues_leaveWhatIsThere() throws Exception {
        basicUnits();
        grocy.add(STORES, 1, "{\"name\":\"S\",\"active\":1}");
        grocy.product(1, "A", GRAM);
        barcode(21, 1, "x1", "250", GRAM).put("shopping_location_id", 1).put("note", "n");
        update();
        List<Object> before = everything();
        grocy.row(BARCODES, 21).put("amount", "many").put("shopping_location_id", "there").putArray("note");
        barcode(22, 1, "x2", null, GRAM).put("amount", "many");
        barcode(23, 1, "x3", "5", null).put("qu_id", "bag");

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("3 2 0 1 0 0");
        assertThat(everything()).containsAll(List.of(before.getFirst()));
        assertThat(barcode("x1").draft()).satisfies(draft -> {
            assertThat(draft.note()).isEqualTo("n");
            assertThat(draft.storeId()).isEqualTo(allStores().getFirst().id());
        });
        assertThat(texts()).as("5 of an unknown unit are not 5 g")
                .containsExactly("A: x1 = 250 Gramm", "A: x2", "A: x3");
        assertThat(said(run, "VALUE_NOT_READABLE")).containsExactly(
                "21: \"shopping_location_id\" is not taken over: Grocy has \"there\" there, which GrocMan cannot read.",
                "21: \"note\" is not taken over: Grocy has \"?\" there, which GrocMan cannot read.",
                "22: \"amount\" is not taken over: Grocy has \"many\" there, which GrocMan cannot read.",
                "23: \"qu_id\" is not taken over: Grocy has \"bag\" there, which GrocMan cannot read.");
        assertThat(saidOfBarcodes(run)).contains(kept(1));
    }

    // --- Products that are refused or left out in the same run (FM-IMP-1, FM-IMP-3) ----------------------------------

    @ParameterizedTest // FM-IMP-3: a new product that does not come has no barcodes; said once for all of them
    @ValueSource(booleans = {true, false})
    void barcodesOfANewProductThatDoesNotCome(boolean refused) throws Exception {
        basicUnits();
        grocy.product(1, "taken", refused ? GRAM : 77);
        grocy.product(2, "other", GRAM);
        barcode(21, 1, "x1", "250", GRAM);
        barcode(22, 1, "x2", null, null);
        barcode(23, 2, "x3", null, null);
        if (refused) {
            createdMeanwhile("TAKEN");
        }

        JsonNode run = update();

        assertThat(codes(run)).contains(refused ? "PRODUCT_REFUSED" : "STOCK_UNIT_MISSING");
        assertThat(counts(run, ENTITY)).isEqualTo("3 1 0 0 2 0");
        assertThat(texts()).containsExactly("other: x3");
        assertThat(saidOfBarcodes(run)).containsExactly("BARCODES_WITHOUT_PRODUCT: Left out: product No. 1 no longer "
                + "exists in Grocy or was not taken over. Barcodes: 2.");
        assertThat(mappings.findBySourceAndEntity(ImportSource.GROCY, ENTITY)).hasSize(1);
    }

    /** The conversion makes the products stage start again without the refused product. */
    @Test // FM-IMP-3, FM-P-4: the barcodes follow, judged by the product as it stays and not as it was planned
    void barcodesOfAProductThatStaysAsItIs() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM).put("qu_id_purchase", PACK);
        productConversion(11, 1, PACK, GRAM, "500");
        barcode(21, 1, "x1", "500", GRAM);
        update();
        StoredProduct before = product("A");
        grocy.row(PRODUCTS, 1).put("name", "taken");
        grocy.row(CONVERSIONS, 11).put("factor", 250);
        grocy.row(BARCODES, 21).put("amount", 250);
        barcode(22, 1, "x2", "500", GRAM);
        barcode(23, 1, "x3", "250", GRAM);
        createdMeanwhile("TAKEN");

        JsonNode run = update();

        assertThat(said(run, "PRODUCT_REFUSED")).hasSize(1);
        assertThat(product("A").draft()).isEqualTo(before.draft());
        assertThat(counts(run, ENTITY)).isEqualTo("3 2 0 1 0 0");
        assertThat(texts()).containsExactly("A: x1 = 500 Gramm", "A: x2 = 500 Gramm", "A: x3");
        assertThat(said(run, "BARCODE_CONTENT_DIFFERS")).singleElement().asString().startsWith("23: ")
                .contains("(Packung) is 500 Gramm");
        assertThat(saidOfBarcodes(run)).hasSize(2).contains(kept(1));
    }

    @Test // FM-IMP-3: messages name a product as it is called after the import, whatever Grocy calls it now
    void messages_nameAProductWhoseNewNameWasRefused() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        grocy.product(2, "B", GRAM);
        barcode(21, 1, "x1", null, null);
        update();
        grocy.row(PRODUCTS, 1).put("name", "taken");
        grocy.row(PRODUCTS, 2).put("name", "free");
        barcode(22, 1, "x2", "0", GRAM);
        barcode(23, 2, "X1", null, null);
        barcode(24, 2, "x4", "0", GRAM);
        createdMeanwhile("TAKEN");

        JsonNode run = update();

        assertThat(said(run, "PRODUCT_REFUSED")).hasSize(1);
        assertThat(namedIn(run, "VALUE_NOT_USABLE")).containsExactly("A: x2", "free: x4");
        assertThat(said(run, "BARCODE_REPEATED")).containsExactly("23: Left out: for GrocMan this is the same barcode "
                + "as x1 (No. 21 in Grocy) of \"A\".");
        assertThat(namedIn(run, "BARCODE_REPEATED")).containsExactly("free: X1");
    }

    @Test // FM-IMP-3, FM-IMP-5: a preview names a product as the import will call it
    void preview_namesAProductByItsNewName() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        update();
        grocy.row(PRODUCTS, 1).put("name", "B");
        barcode(21, 1, "x1", "0", GRAM);

        JsonNode hints = preview(ImportBehaviour.UPDATE).path("hints");

        assertThat(hints.valueStream().filter(hint -> hint.path("code").asString().equals("VALUE_NOT_USABLE"))
                .map(hint -> hint.path("recordName").asString())).containsExactly("B: x1");
    }

    @Test // FM-IMP-3, FM-P-4, D40: an amount without a unit counts in the stock unit, which is never guessed
    void contentInAStockUnitThatCannotBeRead_isSaid() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        update();
        grocy.row(PRODUCTS, 1).put("qu_id_stock", "bag");
        barcode(21, 1, "x1", "250", null);
        barcode(22, 1, "x2", "250", GRAM);
        barcode(23, 1, "x3", null, null);

        assertThat(codesOf(preview(ImportBehaviour.UPDATE).path("hints"))).contains("BARCODE_CONTENT_WITHOUT_UNIT");
        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("3 3 0 0 0 0");
        assertThat(texts()).containsExactly("A: x1", "A: x2 = 250 Gramm", "A: x3");
        assertThat(said(run, "BARCODE_CONTENT_WITHOUT_UNIT")).containsExactly("21: Taken over without content: in "
                + "Grocy it stands for 250 of the stock unit of this product, but Grocy does not say in a readable way "
                + "which unit that is.");
        assertThat(namedIn(run, "BARCODE_CONTENT_WITHOUT_UNIT")).containsExactly("A: x1");
        enter("x1", "2", "Kilogramm");
        run = update();
        assertThat(saidOfBarcodes(run)).as("it has one now").containsExactly(kept(1));
        assertThat(texts()).contains("A: x1 = 2 Kilogramm");
        requireSecondImportChangesNothing();
    }

    @Test // FM-IMP-3: a row of which the product or the barcode cannot be read is left out and says so itself
    void rowsWithoutReadableProductOrCode_areNamed() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        barcode(21, 1, "x1", null, null).put("product_id", "?");
        barcode(22, 1, "x2", null, null).putArray(CODE).add("x");
        barcode(23, 1, "x3", null, null);

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("3 1 0 0 2 0");
        assertThat(said(run, "ROW_NOT_READABLE")).containsExactly(
                "21: Left out: in Grocy \"product_id\" is \"?\" here, which GrocMan cannot read.",
                "22: Left out: in Grocy \"barcode\" is \"?\" here, which GrocMan cannot read.");
        assertThat(saidOfBarcodes(run)).hasSize(2);
        assertThat(texts()).containsExactly("A: x3");
    }

    @Test // FM-IMP-1: the same for a product that is left out because its stock unit is gone
    void barcodesOfAnImportedProductThatIsLeftOut() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM);
        barcode(21, 1, "x1", "500", GRAM);
        update();
        grocy.row(PRODUCTS, 1).put("qu_id_stock", 77);
        grocy.row(BARCODES, 21).put("amount", 250);

        JsonNode run = update();

        assertThat(codes(run)).contains("STOCK_UNIT_MISSING");
        assertThat(texts()).containsExactly("A: x1 = 250 Gramm");
        assertThat(saidOfBarcodes(run)).isEmpty();
    }

    @Test // FM-IMP-2: done again after it was rolled back, the stage saves, counts, says and notes everything once
    void repeatedStage_leavesNothingOfTheAttemptBefore() throws Exception {
        basicUnits();
        grocy.product(1, "A", GRAM).put("qu_id_purchase", PACK);
        barcode(21, 1, "x1", "400", GRAM);
        update();
        grocy.row(BARCODES, 21).putNull("amount").put("note", "changed");
        barcode(22, 1, "x2", "1.23456", GRAM);
        barcode(23, 1, "x3", null, null).put("last_price", 2);
        BarcodeSync target = AopTestUtils.getUltimateTargetObject(barcodeSync);
        doAnswer(call -> {
            call.callRealMethod();
            throw new StageRepetition(new IllegalStateException("taken back"));
        }).doCallRealMethod().when(target).save(any());

        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(counts(run, ENTITY)).isEqualTo("3 2 1 0 0 0");
        assertThat(texts()).containsExactly("A: x1 = 400 Gramm", "A: x2 = 1.2346 Gramm", "A: x3");
        assertThat(codesOf(log(run.path("id").asLong(), "en")).stream()
                .filter(code -> code.startsWith("BARCODE") || code.equals("AMOUNT_ROUNDED")))
                .containsExactlyInAnyOrder("AMOUNT_ROUNDED", "BARCODE_PRICES_LEFT_OUT", "BARCODE_CONTENTS_KEPT");
        assertThat(saidOfBarcodes(run)).contains(kept(1));
        assertThat(mappings.findBySourceAndEntity(ImportSource.GROCY, ENTITY)).hasSize(3);
        requireSecondImportChangesNothing();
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
        barcode(11, 1, "a1", "1.23456", GRAM).put("shopping_location_id", 88).put("note", "n".repeat(5000));
        barcode(12, 1, "a2", "1.23456", GRAM);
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
        assertThat(texts()).containsExactly("A: a2 = 1.2346 Gramm");
        assertThat(said(run, "AMOUNT_ROUNDED")).as("nothing of the refused one was taken over").singleElement()
                .asString().startsWith("12: ");
        assertThat(codes(run)).doesNotContain("NOTE_SHORTENED", "REFERENCE_MISSING");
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

        // writes go in batches of 50; 100 barcodes with their conversions and mappings more
        assertThat(many - few).isLessThanOrEqualTo(6);
        assertThat(statementsOfRun(ImportBehaviour.UPDATE, Map.of()) - fewAgain).as("nothing changed")
                .isLessThanOrEqualTo(2);
        grocy.clear(BARCODES);
        barcodes(2000, MANY, "b");
        assertThat(statementsOfRun(ImportBehaviour.UPDATE, Map.of()) - fewAgain).as("all changed")
                .isLessThanOrEqualTo(16);
        assertThat(storedBarcodes()).filteredOn(barcode -> barcode.draft().barcode().startsWith("b")).hasSize(MANY);
    }
}
