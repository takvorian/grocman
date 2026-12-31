package de.tiktak.grocman.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;

import de.tiktak.grocman.barcode.domain.LookupFailure;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.file.domain.FileService;
import de.tiktak.grocman.masterdata.domain.PreparedPicture;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.ProductSync;
import de.tiktak.grocman.masterdata.domain.ProductView;
import de.tiktak.grocman.masterdata.domain.StoreView;
import de.tiktak.grocman.masterdata.domain.StoredProduct;
import de.tiktak.grocman.masterdata.domain.TestImages;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;

/** The import of the pictures of the products from Grocy (FM-IMP-1, FM-IMP-2, FM-IMP-3, FM-P-9). */
@ExtendWith(OutputCaptureExtension.class)
class GrocyImportPicturesIT extends ImportTestBase {

    private static final String FILE = "picture_file_name";
    private static final String HONEY = "Bl\u00fctenhonig";
    private static final ImportEntity ENTITY = ImportEntity.PICTURE;
    private static final List<ImportScope> BOTH = List.of(ImportScope.MASTER_DATA, ImportScope.PICTURES);

    @Autowired
    private FileService files;

    /** Pictures alone; {@link #importedProducts} brings the products first. */
    @BeforeEach
    void picturesOnly() {
        scope = List.of(ImportScope.PICTURES);
    }

    private void importedProducts() throws Exception {
        scope = List.of(ImportScope.MASTER_DATA);
        assertThat(counts(update(), ImportEntity.PRODUCT)).endsWith(" 0");
        scope = List.of(ImportScope.PICTURES);
    }

    /** Products A, B, ... with a picture each, imported without it. */
    private void products(int number) throws Exception {
        basicUnits();
        for (int id = 1; id <= number; id++) {
            grocy.product(id, name(id), GRAM).put(FILE, "p" + id + ".png");
            grocy.hasPicture("p" + id + ".png", TestImages.jpeg(20 + id, 10));
        }
        importedProducts();
    }

    private static String name(int id) {
        return Character.toString('A' + id - 1);
    }

    private ProductView view(String name) {
        return productService.get(product(name).id());
    }

    private @Nullable Long pictureOf(String name) {
        return view(name).pictureFileId();
    }

    private Set<String> withPicture() {
        return storedProducts().stream().map(product -> product.draft().name()).filter(name -> pictureOf(name) != null)
                .collect(Collectors.toSet());
    }

    private long pictureRequests() {
        return grocy.requests().stream().filter(call -> call.address().getPath().contains(FakeGrocy.PICTURES)).count();
    }

    // --- The recorded household -------------------------------------------------------------------------------------

    @Test // FM-IMP-1, FM-P-9: with the products in one run, from the preview to the third run
    void household_importedTwice() throws Exception {
        scope = BOTH;
        JsonNode preview = preview(ImportBehaviour.UPDATE);
        assertThat(preview.path("stages").valueStream().map(stage -> stage.path("stage").asString()))
                .containsExactly("BASIC_MASTER_DATA", "PRODUCTS", "BARCODES", "PICTURES");
        assertThat(counts(preview, ENTITY)).isEqualTo("1 1 0 0 0 0");
        assertThat(codesOf(preview.path("hints"))).contains("PICTURES_CHECKED_LATER");
        assertThat(pictureRequests()).isZero();

        JsonNode first = imported(ImportBehaviour.UPDATE, answersOf(preview));

        assertThat(counts(first, ENTITY)).isEqualTo("1 1 0 0 0 0");
        assertThat(codes(first)).doesNotContain("PICTURES_CHECKED_LATER");
        assertThat(withPicture()).containsExactly(HONEY);
        Long picture = pictureOf(HONEY);
        assertThat(files.metadata(picture).name()).startsWith("product-picture");
        assertThat(mappingOf(ENTITY, 17)).satisfies(mapping -> {
            assertThat(mapping.getInternalId()).isEqualTo(picture);
            assertThat(mapping.getExternalName()).isEqualTo(FakeGrocy.RECORDED_PICTURE);
        });
        assertThat(pictureRequests()).isEqualTo(1);

        ProductView before = view(HONEY);
        long mapped = mappings.count();
        assertThat(counts(update(), ENTITY)).isEqualTo("1 0 0 1 0 0");
        assertThat(view(HONEY)).isEqualTo(before);
        assertThat(mappings.count()).isEqualTo(mapped);
        assertThat(counts(imported(ImportBehaviour.SKIP, Map.of()), ENTITY)).isEqualTo("1 0 0 1 0 0");
        assertThat(pictureRequests()).as("a known picture is not fetched again").isEqualTo(1);
    }

    @Test // FM-IMP-3: nothing to give pictures to
    void withoutImportedProducts_nothingHappens() throws Exception {
        create(HONEY, "Gramm");

        assertThat(codesOf(preview(ImportBehaviour.UPDATE).path("hints"))).contains("PICTURES_WITHOUT_PRODUCTS")
                .doesNotContain("PICTURES_CHECKED_LATER");
        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(counts(run, ENTITY)).isEqualTo("1 0 0 0 1 0");
        assertThat(codes(run)).contains("PICTURES_WITHOUT_PRODUCTS");
        assertThat(pictureRequests()).isZero();
    }

    @Test // FM-IMP-3, FM-P-9: the pictures alone, after an earlier import of the products
    void picturesAlone_findTheProducts() throws Exception {
        products(2);

        assertThat(counts(preview(ImportBehaviour.UPDATE), ENTITY)).isEqualTo("2 2 0 0 0 0");
        assertThat(counts(update(), ENTITY)).isEqualTo("2 2 0 0 0 0");
        assertThat(withPicture()).containsExactlyInAnyOrder("A", "B");
    }

    @Test // FM-IMP-1, D84 f: only products an import created; the others are counted
    void otherProducts_getNoPicture() throws Exception {
        basicUnits();
        create("Mine", "Gramm");
        grocy.product(1, "Mine", GRAM).put(FILE, FakeGrocy.RECORDED_PICTURE);
        grocy.product(2, "A", GRAM).put(FILE, " ");
        importedProducts();
        grocy.product(3, "New", GRAM).put(FILE, FakeGrocy.RECORDED_PICTURE);

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("2 0 0 0 2 0");
        assertThat(said(run, "PICTURES_OF_OTHER_PRODUCTS")).singleElement().asString().endsWith(": 1.");
        assertThat(said(run, "PICTURES_OF_MISSING_PRODUCTS")).singleElement().asString().endsWith(": 1.");
        assertThat(withPicture()).isEmpty();
        scope = BOTH;
        assertThat(counts(preview(ImportBehaviour.UPDATE), ENTITY)).isEqualTo("2 1 0 0 1 0");
    }

    // --- Again (FM-IMP-1) -------------------------------------------------------------------------------------------

    @Test // FM-IMP-1, FM-P-9: another name in Grocy is another picture; SKIP leaves the present one
    void otherPictureInGrocy() throws Exception {
        products(1);
        update();
        Long first = pictureOf("A");
        grocy.row(PRODUCTS, 1).put(FILE, "new.png");
        grocy.hasPicture("new.png", TestImages.jpeg(40, 40));

        assertThat(counts(imported(ImportBehaviour.SKIP, Map.of()), ENTITY)).isEqualTo("1 0 0 0 1 0");
        assertThat(pictureOf("A")).isEqualTo(first);
        assertThat(counts(update(), ENTITY)).isEqualTo("1 0 1 0 0 0");
        assertThat(pictureOf("A")).isNotNull().isNotEqualTo(first);
        assertThat(files.exists(first)).isFalse();
        assertThat(counts(update(), ENTITY)).isEqualTo("1 0 0 1 0 0");
        grocy.row(PRODUCTS, 1).putNull(FILE);
        assertThat(counts(update(), ENTITY)).isEqualTo("0 0 0 0 0 0");
        assertThat(withPicture()).as("gone in Grocy, it stays").containsExactly("A");
    }

    @Test // FM-IMP-3, FM-P-9: a picture the user set, replaced or removed is never touched
    void pictureOfTheUser_isKept() throws Exception {
        products(3);
        grocy.row(PRODUCTS, 3).putNull(FILE);
        update();
        ProductView a = view("A");
        productService.removePicture(a.id(), a.version());
        ProductView b = view("B");
        pictureService.replace(b.id(), b.version(), TestImages.jpeg(9, 9));
        ProductView c = view("C");
        pictureService.replace(c.id(), c.version(), TestImages.jpeg(9, 9));
        grocy.row(PRODUCTS, 3).put(FILE, "p3.png");
        grocy.row(PRODUCTS, 2).put(FILE, "p3.png");
        List<@Nullable Long> before = Arrays.asList(pictureOf("A"), pictureOf("B"), pictureOf("C"));

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("3 0 0 0 3 0");
        assertThat(said(run, "PICTURE_OF_USER")).hasSize(3);
        assertThat(Arrays.asList(pictureOf("A"), pictureOf("B"), pictureOf("C"))).isEqualTo(before);
    }

    @Test // FM-IMP-1: a product deleted and imported again is another one, and gets its picture again
    void productImportedAgain_getsItsPicture() throws Exception {
        products(1);
        update();
        StoredProduct product = product("A");
        productService.delete(product.id(), product.version());
        importedProducts();

        assertThat(counts(update(), ENTITY)).isEqualTo("1 1 0 0 0 0");
        assertThat(withPicture()).containsExactly("A");
        assertThat(counts(update(), ENTITY)).isEqualTo("1 0 0 1 0 0");
        assertThat(mappings.findBySourceAndEntity(ImportSource.GROCY, ENTITY)).hasSize(1);
    }

    // --- Pictures that cannot be used --------------------------------------------------------------------------------

    @Test // FM-IMP-2, FM-P-9: each costs only itself, and says why; the next import tries again
    void unusablePictures_areMessages(CapturedOutput output) throws Exception {
        products(7);
        grocy.row(PRODUCTS, 1).put(FILE, "../secret/gone.png");
        grocy.hasPicture("p2.png", new byte[0]);
        grocy.hasPicture("p3.png", "<svg/>".getBytes(StandardCharsets.UTF_8));
        grocy.fails(FakeGrocy.pictureOf("p4.png"), LookupFailure.TOO_LARGE);
        grocy.fails(FakeGrocy.pictureOf("p5.png"), LookupFailure.TIMEOUT);
        grocy.row(PRODUCTS, 6).put(FILE, FakeGrocy.KEY + ".png");

        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(counts(run, ENTITY)).isEqualTo("7 1 0 0 6 0");
        assertThat(said(run, "PICTURE_NOT_FOUND")).containsExactly(
                "1: Picture not taken over: Grocy does not have the file.");
        assertThat(said(run, "PICTURE_EMPTY")).singleElement().asString().startsWith("2: ");
        assertThat(said(run, "PICTURE_REFUSED")).singleElement().asString().startsWith("3: Picture not taken over: ");
        assertThat(said(run, "PICTURE_TOO_LARGE")).containsExactly(
                "4: Picture not taken over: the file is larger than 10 MiB.");
        assertThat(said(run, "PICTURE_NOT_READ")).singleElement().asString().startsWith("5: ");
        assertThat(said(run, "KEY_IN_TEXT")).singleElement().asString().startsWith("6: ");
        assertThat(withPicture()).containsExactly("G");
        assertThat(output.getAll()).doesNotContain("secret/gone");
        grocy.hasPicture("p2.png", TestImages.jpeg(9, 9));
        assertThat(counts(update(), ENTITY)).startsWith("7 1 0 1 5 0");
    }

    @Test // FM-L-2, FM-P-9: the decoder is busy: one more attempt, then a message
    void busyDecoder_isTriedOnceMore() throws Exception {
        products(2);
        ConflictException busy = new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
        doThrow(busy).doCallRealMethod().doThrow(busy).doThrow(busy).doCallRealMethod()
                .when(pictureService).prepare(any());

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("2 1 0 0 1 0");
        assertThat(said(run, "PICTURE_NOT_DECODED_IN_TIME")).singleElement().asString().startsWith("2: ");
        assertThat(withPicture()).containsExactly("A");
    }

    @Test // FM-P-9, FM-IMP-2: read and decoded outside any transaction; what changed meanwhile is respected
    void productChangedWhileItsPictureIsRead() throws Exception {
        products(4);
        AtomicReference<Boolean> inTransaction = new AtomicReference<>(false);
        grocy.beforeAnswer(path -> {
            if (path.startsWith(FakeGrocy.PICTURES)) {
                inTransaction.accumulateAndGet(TransactionSynchronizationManager.isActualTransactionActive(),
                        Boolean::logicalOr);
            }
        });
        doAnswer(call -> {
            StoredProduct product = product("A");
            productService.delete(product.id(), product.version());
            return call.callRealMethod();
        }).doAnswer(call -> {
            Object prepared = call.callRealMethod();
            ProductView b = view("B");
            productService.attachPicture(b.id(), b.version(),
                    (PreparedPicture) prepared);
            return prepared;
        }).doAnswer(call -> {
            change("C", draft -> withLinks(draft, new ProductLinks(null, null, draft.links().stockUnitId(), null, null,
                    null, null, null, null)));
            return call.callRealMethod();
        }).doCallRealMethod().when(pictureService).prepare(any());

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("4 2 0 0 2 0");
        assertThat(said(run, "PICTURE_PRODUCT_CHANGED")).singleElement().asString().startsWith("1: ");
        assertThat(said(run, "PICTURE_OF_USER")).singleElement().asString().startsWith("2: ");
        assertThat(withPicture()).containsExactlyInAnyOrder("B", "C", "D");
        assertThat(inTransaction.get()).isFalse();
    }

    // --- The whole stage --------------------------------------------------------------------------------------------

    /** From the first picture on, Grocy answers nothing else either. */
    private void grocyIsGone() {
        grocy.beforeAnswer(path -> {
            if (path.startsWith(FakeGrocy.PICTURES)) {
                grocy.fails(FakeGrocy.INFO, LookupFailure.UNREACHABLE);
            }
        });
    }

    @Test // FM-IMP-2: Grocy goes away: after a few attempts the stage ends, and what is saved stays
    void grocyGoesAway_endsTheStage() throws Exception {
        products(9);
        IntStream.rangeClosed(3, 9).forEach(id ->
                grocy.fails(FakeGrocy.pictureOf("p" + id + ".png"), LookupFailure.UNREACHABLE));
        grocyIsGone();

        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("FAILED");
        assertThat(run.path("stages").get(0).path("status").asString()).isEqualTo("FAILED");
        assertThat(counts(run, ENTITY)).isEqualTo("9 2 0 0 4 3");
        assertThat(said(run, "PICTURE_NOT_READ")).hasSize(PictureTransfer.MAX_FAILURES_IN_A_ROW)
                .first().isEqualTo("3: Picture not taken over: Grocy did not answer. No connection to this address.");
        assertThat(said(run, "SOURCE_LOST")).singleElement().asString().contains("is kept");
        assertThat(withPicture()).containsExactlyInAnyOrder("A", "B");
        assertThat(pictureRequests()).isEqualTo(2 + PictureTransfer.MAX_FAILURES_IN_A_ROW);
        grocy.reset();
        products(9);
        assertThat(counts(update(), ENTITY)).isEqualTo("9 7 0 2 0 0");
    }

    @Test // FM-IMP-2: Grocy is there but cannot deliver some: each costs only itself, however many there are
    void unreadablePictures_doNotBlockTheOthers() throws Exception {
        products(12);
        IntStream.rangeClosed(1, 5).forEach(id ->
                grocy.answers(FakeGrocy.pictureOf("p" + id + ".png"), 500, "{}"));
        IntStream.rangeClosed(6, 8).forEach(id ->
                grocy.fails(FakeGrocy.pictureOf("p" + id + ".png"), LookupFailure.TIMEOUT));

        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(counts(run, ENTITY)).isEqualTo("12 4 0 0 8 0");
        assertThat(withPicture()).containsExactlyInAnyOrder("I", "J", "K", "L");
        assertThat(said(run, "PICTURE_NOT_DELIVERED")).hasSize(5).first()
                .isEqualTo("1: Picture not taken over: Grocy answered, but without the file (HTTP 500).");
        assertThat(said(run, "PICTURE_NOT_READ")).hasSize(3).first()
                .isEqualTo("6: Picture not taken over: Grocy did not answer. No complete answer in time.");
        assertThat(codes(run)).doesNotContain("SOURCE_LOST");
    }

    @Test // FM-IMP-2: the count begins anew once Grocy has answered; gone later, it still ends the stage
    void grocyGoesAwayAfterItWasAsked() throws Exception {
        products(12);
        IntStream.rangeClosed(1, 12).forEach(id ->
                grocy.fails(FakeGrocy.pictureOf("p" + id + ".png"), LookupFailure.TIMEOUT));
        grocy.beforeAnswer(path -> {
            if (path.equals(FakeGrocy.pictureOf("p6.png"))) {
                grocy.fails(FakeGrocy.INFO, LookupFailure.TIMEOUT);
            }
        });

        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("FAILED");
        assertThat(counts(run, ENTITY)).isEqualTo("12 0 0 0 9 3");
        assertThat(pictureRequests()).isEqualTo(10);
    }

    @ParameterizedTest // FM-IMP-2: an answer about a file shows that Grocy is there
    @ValueSource(strings = {"404", "400", "TOO_LARGE"})
    void answerAboutAFile_beginsTheCountAnew(String answer) throws Exception {
        products(9);
        IntStream.of(1, 2, 3, 4, 6, 7, 8, 9).forEach(id ->
                grocy.fails(FakeGrocy.pictureOf("p" + id + ".png"), LookupFailure.TIMEOUT));
        if ("TOO_LARGE".equals(answer)) {
            grocy.fails(FakeGrocy.pictureOf("p5.png"), LookupFailure.TOO_LARGE);
        } else {
            grocy.answers(FakeGrocy.pictureOf("p5.png"), Integer.parseInt(answer), "{}");
        }
        grocyIsGone();

        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(counts(run, ENTITY)).isEqualTo("9 0 0 0 9 0");
    }

    @Test // FM-IMP-2, FM-P-9: a product changed while its picture is attached costs only that picture
    void productChangedWhileItsPictureIsAttached() throws Exception {
        products(2);
        ProductSync target = AopTestUtils.getUltimateTargetObject(productSync);
        doAnswer(call -> {
            Object read = call.callRealMethod();
            CompletableFuture.runAsync(() -> change("A", draft -> withLinks(draft, new ProductLinks(null, null,
                    draft.links().stockUnitId(), null, null, null, null, null, null)))).join();
            return read;
        }).doCallRealMethod().when(target).findPicture(anyLong());

        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(counts(run, ENTITY)).isEqualTo("2 1 0 0 1 0");
        assertThat(said(run, "PICTURE_PRODUCT_CHANGED")).singleElement().asString().startsWith("1: ");
        assertThat(withPicture()).containsExactly("B");
    }

    @Test // FM-IMP-1, D84 r: only a completed run of the master data says that the numbers are those of this address
    void anotherAddress_isSettledByTheMasterDataOnly() throws Exception {
        products(1);
        update();
        String other = "http://other.example.org";
        grocy.movesTo(other);
        connect(other, FakeGrocy.KEY);
        grocy.row(PRODUCTS, 1).put(FILE, "new.png");
        grocy.hasPicture("new.png", TestImages.jpeg(40, 40));
        String warning = "SOURCE_ADDRESS_CHANGED";
        assertThat(codesOf(preview(ImportBehaviour.UPDATE).path("hints"))).contains(warning);

        JsonNode pictures = update();

        assertThat(counts(pictures, ENTITY)).isEqualTo("1 0 1 0 0 0");
        assertThat(codes(pictures)).containsExactly(warning);
        assertThat(codes(update())).as("still").containsExactly("SOURCE_ADDRESSES_MIXED");
        connectTo(FakeGrocy.ADDRESS);
        assertThat(previewed()).as("a picture by the numbers of the other one").containsExactly(MIXED);
        connectTo(other);
        scope = BOTH;
        assertThat(previewed()).containsExactly(MIXED);
        assertThat(logged(update())).as("the run that settles it").containsExactly(MIXED);
        assertThat(logged(update())).isEmpty();
        scope = List.of(ImportScope.PICTURES);
        assertThat(codes(update())).isEmpty();
    }

    @Test // FM-IMP-1, D84 r: records of a new address saved by a run that failed later do not end the warning
    void anotherAddress_isNotSettledByAFailedRun() throws Exception {
        products(1);
        update();
        String other = "http://other.example.org";
        grocy.movesTo(other);
        connect(other, FakeGrocy.KEY);
        grocy.add(STORES, 1, "{\"name\":\"S\",\"active\":1}");
        grocy.answers("/api/objects/" + BARCODES, 500, "{}");
        scope = List.of(ImportScope.MASTER_DATA);

        assertThat(update().path("status").asString()).isEqualTo("FAILED");

        assertThat(allStores()).as("saved by its first stage").hasSize(1);
        grocy.answers("/api/objects/" + BARCODES, 200, "[]");
        assertThat(codesOf(preview(ImportBehaviour.UPDATE).path("hints"))).contains("SOURCE_ADDRESSES_MIXED");
    }

    @Test // FM-IMP-1, D84 r: records known only from a run that failed later came from its address all the same
    void anotherAddress_afterAFirstRunThatFailed() throws Exception {
        basicUnits();
        grocy.fails("/api/objects/" + BARCODES, LookupFailure.TIMEOUT);
        scope = List.of(ImportScope.MASTER_DATA);
        assertThat(update().path("status").asString()).isEqualTo("FAILED");
        String other = "http://other.example.org";
        grocy.movesTo(other);
        connect(other, FakeGrocy.KEY);
        grocy.reset();
        grocy.movesTo(other);

        assertThat(codesOf(preview(ImportBehaviour.UPDATE).path("hints"))).contains("SOURCE_ADDRESS_CHANGED");
    }

    // --- Records of two addresses (FM-IMP-1, D84 s) ------------------------------------------------------------------

    /** Its first stage saves a store, its last one fails. */
    private JsonNode failedRunWithNewStore(long id) throws Exception {
        grocy.add(STORES, id, "{\"name\":\"S" + id + "\",\"active\":1}");
        grocy.fails("/api/objects/" + BARCODES, LookupFailure.TIMEOUT);
        scope = List.of(ImportScope.MASTER_DATA);
        JsonNode run = update();
        assertThat(run.path("status").asString()).isEqualTo("FAILED");
        assertThat(allStores()).extracting(StoreView::name).contains("S" + id);
        grocy.answersAgain("/api/objects/" + BARCODES);
        return run;
    }

    @Test // FM-IMP-1, D84 s: back at the old address, the records of the other one are still there
    void recordsOfTwoAddresses_areAWarningEverywhere() throws Exception {
        products(1);
        scope = List.of(ImportScope.MASTER_DATA);
        update();
        connectTo(OTHER);
        assertThat(logged(failedRunWithNewStore(1))).containsExactly(CHANGED);

        assertThat(previewed()).as("there").containsExactly(MIXED);
        connectTo(FakeGrocy.ADDRESS);
        assertThat(previewed()).as("and here").containsExactly(MIXED);
        scope = List.of(ImportScope.PICTURES);
        assertThat(said(update(), MIXED)).as("does not settle it").containsExactly("-: The records known so far come "
                + "from more than one address: an import from " + OTHER + " saved some, and no import of "
                + "the master data has been completed since. If it was not the same Grocy at every address, do not "
                + "start the import: records would be mixed up by their numbers.");
        assertThat(logged(failedRunWithNewStore(2))).as("neither").containsExactly(MIXED);
        assertThat(previewed()).containsExactly(MIXED);
        assertThat(logged(update())).as("the run that settles it").containsExactly(MIXED);
        assertThat(previewed()).isEmpty();
        assertThat(logged(update())).isEmpty();
        connectTo(OTHER);
        assertThat(previewed()).containsExactly(CHANGED);
    }

    @Test // FM-IMP-1, D84 s: completed there, the records are those of the other address
    void completedRunElsewhere_makesTheOldAddressTheOtherOne() throws Exception {
        products(1);
        scope = List.of(ImportScope.MASTER_DATA);
        update();
        connectTo(OTHER);
        grocy.add(STORES, 1, "{\"name\":\"S1\",\"active\":1}");
        assertThat(logged(update())).containsExactly(CHANGED);
        assertThat(previewed()).isEmpty();

        connectTo(FakeGrocy.ADDRESS);

        assertThat(previewed()).containsExactly(CHANGED);
        assertThat(logged(update())).containsExactly(CHANGED);
    }

    @Test // FM-IMP-1, D84 s: a failed run at the known address adds nothing of another one
    void failedRunAtTheKnownAddress_isNoWarning() throws Exception {
        products(1);
        scope = List.of(ImportScope.MASTER_DATA);
        update();

        assertThat(logged(failedRunWithNewStore(1))).isEmpty();

        assertThat(previewed()).isEmpty();
        connectTo(OTHER);
        assertThat(previewed()).containsExactly(CHANGED);
    }

    @Test // FM-IMP-1, D84 s: a completed run that found nothing leaves no records another address could add to
    void firstRecordsAfterAnEmptyRun_areThoseOfTheirAddress() throws Exception {
        onlyTables();
        scope = List.of(ImportScope.MASTER_DATA);
        update();
        assertThat(mappings.count()).isZero();
        connectTo(OTHER);

        assertThat(logged(failedRunWithNewStore(1))).isEmpty();

        assertThat(previewed()).isEmpty();
        connectTo(FakeGrocy.ADDRESS);
        assertThat(previewed()).containsExactly(CHANGED);
    }

    @Test // FM-IMP-3, FM-IMP-5: a product whose row cannot be taken over is still there, in the preview as in the run
    void pictureOfAProductWhoseNameCannotBeRead_isPlanned() throws Exception {
        products(1);
        grocy.row(PRODUCTS, 1).putArray("name").add("A");
        scope = BOTH;

        assertThat(counts(preview(ImportBehaviour.UPDATE), ENTITY)).isEqualTo("1 1 0 0 0 0");
        assertThat(counts(update(), ENTITY)).isEqualTo("1 1 0 0 0 0");
        assertThat(withPicture()).containsExactly("A");
    }

    // --- Pictures without an answer (FM-IMP-2, D85 i) ----------------------------------------------------------------

    private void withoutAnswer(int first, int last) {
        IntStream.rangeClosed(first, last).forEach(id ->
                grocy.fails(FakeGrocy.pictureOf("p" + id + ".png"), LookupFailure.TIMEOUT));
    }

    @Test // FM-IMP-2, D85 i: each costs the whole time limit, so after ten of them no more are fetched in this run
    void tenPicturesWithoutAnswer_endTheFetching() throws Exception {
        products(13);
        withoutAnswer(1, 4);
        withoutAnswer(6, 11);

        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(counts(run, ENTITY)).isEqualTo("13 1 0 0 12 0");
        assertThat(pictureRequests()).isEqualTo(11);
        assertThat(said(run, "PICTURE_NOT_READ")).hasSize(PictureTransfer.MAX_TIMEOUTS);
        assertThat(said(run, "PICTURES_NOT_FETCHED")).containsExactly("-: For 10 pictures no complete answer came in "
                + "time, so the other pictures were not fetched any more: 2. The next import asks for them before it "
                + "asks again for those that did not come in time.");
        IntStream.rangeClosed(1, 11).forEach(id -> grocy.answersAgain(FakeGrocy.pictureOf("p" + id + ".png")));
        assertThat(counts(update(), ENTITY)).isEqualTo("13 12 0 1 0 0");
    }

    @Test // FM-P-9, FM-IMP-3: a file name that is no text is said, and the picture there is stays
    void fileNameThatCannotBeRead_isSaid() throws Exception {
        products(2);
        update();
        Long before = pictureOf("A");
        grocy.row(PRODUCTS, 1).putArray(FILE).add("p1.png");

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("2 0 0 1 1 0");
        assertThat(said(run, "VALUE_NOT_READABLE")).containsExactly("1: \"picture_file_name\" is not taken over: Grocy "
                + "has \"?\" there, which GrocMan cannot read.");
        assertThat(pictureOf("A")).isEqualTo(before);
    }

    /** The numbers of the products whose pictures were asked for since, in that order. */
    private List<Integer> askedSince(int earlier) {
        Map<String, Integer> numbers = IntStream.rangeClosed(1, 26).boxed()
                .collect(Collectors.toMap(id -> FakeGrocy.pictureOf("p" + id + ".png"), id -> id));
        return picturesAskedForSince(earlier).filter(numbers::containsKey).map(numbers::get).toList();
    }

    private Stream<String> picturesAskedForSince(int earlier) {
        return grocy.requests().stream().skip(earlier).map(call -> call.address().getPath())
                .filter(path -> path.contains(FakeGrocy.PICTURES))
                .map(path -> path.substring(path.indexOf(FakeGrocy.PICTURES)));
    }

    private List<Integer> askedBy(ImportBehaviour behaviour) throws Exception {
        int earlier = grocy.requests().size();
        imported(behaviour, Map.of());
        return askedSince(earlier);
    }

    private static List<Integer> numbers(int first, int last) {
        return IntStream.rangeClosed(first, last).boxed().toList();
    }

    private static List<Integer> numbers(List<Integer> first, List<Integer> then) {
        return Stream.concat(first.stream(), then.stream()).toList();
    }

    @Test // FM-P-9, FM-IMP-3: ten that never come in time do not keep back those behind them
    void picturesThatNeverCome_doNotStarveTheOthers() throws Exception {
        products(15);
        withoutAnswer(1, 10);

        assertThat(askedBy(ImportBehaviour.UPDATE)).isEqualTo(numbers(1, 10));
        assertThat(withPicture()).isEmpty();
        assertThat(askedBy(ImportBehaviour.UPDATE)).isEqualTo(numbers(numbers(11, 15), numbers(1, 10)));
        assertThat(withPicture()).containsExactlyInAnyOrder("K", "L", "M", "N", "O");
        ProductView loaded = view("K");
        assertThat(askedBy(ImportBehaviour.UPDATE)).isEqualTo(numbers(1, 10));
        assertThat(withPicture()).hasSize(5);
        assertThat(view("K")).isEqualTo(loaded);
    }

    @Test // FM-P-9, FM-IMP-3: with more of them than one run waits for, each run goes on where the last one ended
    void morePicturesThatNeverComeThanARunWaitsFor() throws Exception {
        products(25);
        withoutAnswer(1, 23);

        assertThat(askedBy(ImportBehaviour.UPDATE)).isEqualTo(numbers(1, 10));
        assertThat(askedBy(ImportBehaviour.SKIP)).isEqualTo(numbers(11, 20));
        assertThat(askedBy(ImportBehaviour.UPDATE)).isEqualTo(numbers(numbers(21, 25), numbers(1, 7)));
        assertThat(withPicture()).containsExactlyInAnyOrder("X", "Y");
        assertThat(askedBy(ImportBehaviour.UPDATE)).as("the longest wait first")
                .isEqualTo(numbers(numbers(8, 10), numbers(11, 17)));
        grocy.answersAgain(FakeGrocy.pictureOf("p18.png"));
        assertThat(askedBy(ImportBehaviour.UPDATE)).startsWith(18, 19, 20, 21);
        assertThat(withPicture()).containsExactlyInAnyOrder("R", "X", "Y");
    }

    @Test // FM-P-9, FM-IMP-3: the log says that it was not the first time; once it has come, nothing is left of it
    void pictureThatCameTooLateOnce_isAskedForLastAndComesLater() throws Exception {
        products(3);
        withoutAnswer(1, 1);
        String first = "1: Picture not taken over: Grocy did not answer. No complete answer in time.";
        String again = "1: Picture not taken over: Grocy gave no complete answer in time, and an earlier import did "
                + "not get this picture either. Every import asks for such pictures after the others.";

        JsonNode run = update();
        assertThat(said(run, "PICTURE_NOT_READ")).containsExactly(first);
        assertThat(counts(run, ENTITY)).isEqualTo("3 2 0 0 1 0");
        run = update();
        assertThat(said(run, "PICTURE_NOT_IN_TIME_AGAIN")).containsExactly(again);
        assertThat(codes(run)).doesNotContain("PICTURE_NOT_READ");
        grocy.row(PRODUCTS, 1).put(FILE, "other.png");
        grocy.fails(FakeGrocy.pictureOf("other.png"), LookupFailure.TIMEOUT);
        assertThat(said(update(), "PICTURE_NOT_READ")).as("another file").containsExactly(first);
        grocy.product(4, "D", GRAM).put(FILE, "p4.png");
        grocy.hasPicture("p4.png", TestImages.jpeg(9, 9));
        importedProducts();
        grocy.answersAgain(FakeGrocy.pictureOf("other.png"));
        grocy.hasPicture("other.png", TestImages.jpeg(9, 9));

        int earlier = grocy.requests().size();
        assertThat(counts(update(), ENTITY)).isEqualTo("4 2 0 2 0 0");

        assertThat(picturesAskedForSince(earlier)).containsExactly(FakeGrocy.pictureOf("p4.png"),
                FakeGrocy.pictureOf("other.png"));
        assertThat(mappingOf(ENTITY, 1)).satisfies(mapping -> {
            assertThat(mapping.getInternalId()).isEqualTo(pictureOf("A"));
            assertThat(mapping.isRecordCreated()).isTrue();
            assertThat(mapping.getMissedTurn()).isNull();
        });
        List<ImportMapping> known = mappings.findAll();
        List<ProductView> before = Stream.of("A", "B", "C", "D").map(this::view).toList();
        assertThat(counts(update(), ENTITY)).isEqualTo("4 0 0 4 0 0");
        assertThat(Stream.of("A", "B", "C", "D").map(this::view)).isEqualTo(before);
        assertThat(mappings.findAll()).usingRecursiveComparison().isEqualTo(known);
    }

    @Test // FM-P-9, FM-IMP-3: a new file that does not come leaves the picture there is, and what is known about it
    void newPictureThatDoesNotCome_leavesTheOldOne() throws Exception {
        products(2);
        update();
        Long old = pictureOf("A");
        grocy.row(PRODUCTS, 1).put(FILE, "new.png");
        grocy.fails(FakeGrocy.pictureOf("new.png"), LookupFailure.TIMEOUT);

        assertThat(counts(update(), ENTITY)).isEqualTo("2 0 0 1 1 0");
        assertThat(codes(update())).containsExactly("PICTURE_NOT_IN_TIME_AGAIN");

        assertThat(pictureOf("A")).isEqualTo(old);
        grocy.row(PRODUCTS, 1).put(FILE, "p1.png");
        assertThat(counts(update(), ENTITY)).as("still the one it was").isEqualTo("2 0 0 2 0 0");
        grocy.row(PRODUCTS, 1).put(FILE, "new.png");
        grocy.answersAgain(FakeGrocy.pictureOf("new.png"));
        grocy.hasPicture("new.png", TestImages.jpeg(9, 9));
        assertThat(counts(update(), ENTITY)).isEqualTo("2 0 1 1 0 0");
        assertThat(pictureOf("A")).isNotEqualTo(old);
    }

    @Test // FM-P-9, FM-IMP-3: Grocy may answer nothing else while it waits for them: the next run begins behind
    void picturesThatBlockGrocy_areNotTheFirstOnesAgain() throws Exception {
        products(7);
        withoutAnswer(1, 5);
        grocy.beforeAnswer(path -> {
            if (path.equals(FakeGrocy.pictureOf("p5.png"))) {
                grocy.fails(FakeGrocy.INFO, LookupFailure.TIMEOUT);
            }
        });

        assertThat(update().path("status").asString()).isEqualTo("FAILED");
        grocy.answersAgain(FakeGrocy.INFO);
        assertThat(update().path("status").asString()).isEqualTo("FAILED");

        assertThat(withPicture()).containsExactlyInAnyOrder("F", "G");
    }

    @Test // FM-P-9: whatever can pass is asked for last, what Grocy refuses for good keeps its place
    void picturesThatFailForAReasonThatCanPass_areAskedForLast() throws Exception {
        products(6);
        grocy.fails(FakeGrocy.pictureOf("p1.png"), LookupFailure.UNREACHABLE);
        grocy.answers(FakeGrocy.pictureOf("p2.png"), 500, "{}");
        grocy.answers(FakeGrocy.pictureOf("p3.png"), 404, "{}");
        grocy.fails(FakeGrocy.pictureOf("p4.png"), LookupFailure.TOO_LARGE);
        grocy.hasPicture("p5.png", new byte[] {1, 2, 3});
        grocy.answers(FakeGrocy.pictureOf("p6.png"), 403, "{}");

        assertThat(askedBy(ImportBehaviour.UPDATE)).isEqualTo(numbers(1, 6));
        assertThat(askedBy(ImportBehaviour.UPDATE)).isEqualTo(numbers(numbers(3, 6), numbers(1, 2)));
        grocy.fails(FakeGrocy.pictureOf("p2.png"), LookupFailure.TIMEOUT);
        JsonNode run = update();

        assertThat(said(run, "PICTURE_NOT_READ")).singleElement().asString().startsWith("1: ");
        assertThat(said(run, "PICTURE_NOT_IN_TIME_AGAIN")).singleElement().asString().startsWith("2: ");
        grocy.answersAgain(FakeGrocy.pictureOf("p1.png"));
        assertThat(counts(update(), ENTITY)).isEqualTo("6 1 0 0 5 0");
        assertThat(mappingOf(ENTITY, 1).getMissedTurn()).isNull();
    }

    @Test // FM-P-9, FM-IMP-3: a connection that breaks at the same pictures every time does not keep back the others
    void picturesThatBreakTheConnection_areNotTheFirstOnesAgain() throws Exception {
        products(7);
        IntStream.rangeClosed(1, 5).forEach(id ->
                grocy.fails(FakeGrocy.pictureOf("p" + id + ".png"), LookupFailure.UNREACHABLE));
        grocy.beforeAnswer(path -> {
            if (path.equals(FakeGrocy.pictureOf("p5.png"))) {
                grocy.fails(FakeGrocy.INFO, LookupFailure.UNREACHABLE);
            }
        });

        assertThat(update().path("status").asString()).isEqualTo("FAILED");
        grocy.answersAgain(FakeGrocy.INFO);
        assertThat(askedBy(ImportBehaviour.UPDATE)).isEqualTo(numbers(numbers(6, 7), numbers(1, 5)));

        assertThat(withPicture()).containsExactlyInAnyOrder("F", "G");
    }

    @ParameterizedTest // FM-P-9: a server or a proxy that says "not now" may answer the next time
    @ValueSource(ints = {408, 429})
    void picturesRefusedForNow_areNotTheFirstOnesAgain(int status) throws Exception {
        products(8);
        IntStream.rangeClosed(1, 5).forEach(id -> grocy.answers(FakeGrocy.pictureOf("p" + id + ".png"), status, "{}"));
        grocy.answers(FakeGrocy.pictureOf("p6.png"), 403, "{}");
        grocy.beforeAnswer(path -> {
            if (path.equals(FakeGrocy.pictureOf("p5.png"))) {
                grocy.answers(FakeGrocy.INFO, status, "{}");
            }
        });

        assertThat(update().path("status").asString()).isEqualTo("FAILED");
        grocy.hasVersion("4.5.0");
        assertThat(askedBy(ImportBehaviour.UPDATE)).as("what is refused for good keeps its place")
                .isEqualTo(numbers(numbers(6, 8), numbers(1, 5)));

        assertThat(withPicture()).containsExactlyInAnyOrder("G", "H");
    }

    @Test // FM-P-9: a picture that comes costs the same number of statements each, one that does not costs less
    void statementsPerPicture() throws Exception {
        products(12);
        IntStream.rangeClosed(5, 12).forEach(id -> grocy.row(PRODUCTS, id).putNull(FILE));
        withoutAnswer(1, 2);
        long twoCome = statementsOfRun(ImportBehaviour.UPDATE, Map.of()); // C, D come, A, B do not
        IntStream.rangeClosed(5, 12).forEach(id -> grocy.row(PRODUCTS, id).put(FILE, "p" + id + ".png"));
        long eightCome = statementsOfRun(ImportBehaviour.UPDATE, Map.of()); // E to L; A, B do not again
        IntStream.rangeClosed(1, 2).forEach(id -> grocy.answersAgain(FakeGrocy.pictureOf("p" + id + ".png")));
        long afterMissed = statementsOfRun(ImportBehaviour.UPDATE, Map.of());
        long nothing = statementsOfRun(ImportBehaviour.UPDATE, Map.of());

        assertThat(nothing).as("one more that is known costs nothing").isLessThanOrEqualTo(22);
        assertThat(eightCome - twoCome).as("six more that come").isLessThanOrEqualTo(6 * 11);
        assertThat(twoCome - nothing).as("two that come and two marks").isLessThanOrEqualTo(2 * 11 + 2 * 4);
        assertThat(afterMissed - nothing).as("two that come at last").isLessThanOrEqualTo(2 * 13);
    }

    @Test // FM-IMP-2, D85 i: one less, and answers about files and lost connections, do not end it
    void ninePicturesWithoutAnswer_doNotEndTheFetching() throws Exception {
        products(14);
        withoutAnswer(1, 9);
        grocy.answers(FakeGrocy.pictureOf("p10.png"), 404, "{}");
        grocy.fails(FakeGrocy.pictureOf("p11.png"), LookupFailure.TOO_LARGE);
        grocy.answers(FakeGrocy.pictureOf("p12.png"), 500, "{}");
        grocy.hasPicture("p13.png", new byte[] {1, 2, 3});

        JsonNode run = update();

        assertThat(counts(run, ENTITY)).isEqualTo("14 1 0 0 13 0");
        assertThat(withPicture()).containsExactly("N");
        assertThat(codes(run)).doesNotContain("PICTURES_NOT_FETCHED");
    }

    @Test // FM-IMP-2, D85 i: nothing is left that was not fetched
    void tenPicturesWithoutAnswer_andNoOther() throws Exception {
        products(10);
        withoutAnswer(1, 10);

        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(codes(run)).doesNotContain("PICTURES_NOT_FETCHED");
    }

    @Test // FM-IMP-2: failures that do not follow each other are failures of single pictures
    void failuresNotInARow_doNotEndTheStage() throws Exception {
        products(9);
        IntStream.of(1, 2, 3, 4, 6, 7, 8, 9).forEach(id ->
                grocy.fails(FakeGrocy.pictureOf("p" + id + ".png"), LookupFailure.TIMEOUT));
        grocyIsGone();

        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(counts(run, ENTITY)).isEqualTo("9 1 0 0 8 0");
    }

    @Test // FM-IMP-2: an unexpected failure keeps what is saved, too
    void unexpectedFailure_keepsWhatIsSaved() throws Exception {
        products(3);
        doCallRealMethodThenFail();

        JsonNode run = update();

        assertThat(run.path("status").asString()).isEqualTo("FAILED");
        assertThat(counts(run, ENTITY)).isEqualTo("3 1 0 0 0 2");
        assertThat(codes(run)).contains("UNEXPECTED_FAILURE_PARTLY_SAVED");
        assertThat(withPicture()).containsExactly("A");
    }

    private void doCallRealMethodThenFail() {
        doCallRealMethod().doThrow(new IllegalStateException("defect"))
                .when(pictureService).prepare(any());
    }

    @Test // FM-IMP-2, FM-IMP-5: the application stops between two pictures: the first is kept, the log says so
    void closingDuringThePictures_keepsWhatIsSaved() throws Exception {
        products(3);
        CountDownLatch arrived = new CountDownLatch(1);
        grocy.beforeAnswer(path -> {
            if (path.equals(FakeGrocy.pictureOf("p2.png"))) {
                arrived.countDown();
                try {
                    new CountDownLatch(1).await();
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        doAnswer(call -> {
            if (Thread.currentThread().isInterrupted()) {
                throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION); // as the decoder answers then
            }
            return call.callRealMethod();
        }).when(pictureService).prepare(any());
        ImportRunner closed = new ImportRunner(access, allStages, reader, runLog, origins, rememberedAnswers,
                entityManager, transactions);
        long id = closed.start(new ImportRequest(Set.of(ImportScope.PICTURES), ImportBehaviour.UPDATE, Map.of()));
        assertThat(arrived.await(60, TimeUnit.SECONDS)).isTrue();
        assertThat(closed.liveCounts(id, ImportStageKey.PICTURES).get(ENTITY)).satisfies(count -> {
            assertThat(count.read()).isEqualTo(3);
            assertThat(count.created()).as("moves with every picture").isEqualTo(1);
        });

        closed.close();
        await().until(closed::isIdle);

        assertThat(withPicture()).containsExactly("A");
        startUp.get("interruptedImportsAtStart").afterSingletonsInstantiated();
        JsonNode run = run(id);
        assertThat(run.path("status").asString()).isEqualTo("INTERRUPTED");
        assertThat(run.path("stages").get(0).path("status").asString()).isEqualTo("INTERRUPTED");
        assertThat(counts(run, ENTITY)).startsWith("3 1 0 0 0");
        assertThat(codes(run)).containsExactly("RUN_INTERRUPTED_PARTLY_SAVED");
        grocy.beforeAnswer(path -> { });
        assertThat(counts(update(), ENTITY)).isEqualTo("3 2 0 1 0 0");
    }
}
