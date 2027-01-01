package de.tiktak.grocman.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import de.tiktak.grocman.importing.persistence.ImportAnswerRepository;
import de.tiktak.grocman.importing.persistence.ImportMappingRepository;
import de.tiktak.grocman.importing.persistence.ImportRunMessageRepository;
import de.tiktak.grocman.importing.persistence.ImportRunRepository;
import de.tiktak.grocman.masterdata.domain.BarcodeSync;
import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.ConversionDraft;
import de.tiktak.grocman.masterdata.domain.ConversionFilter;
import de.tiktak.grocman.masterdata.domain.ConversionScope;
import de.tiktak.grocman.masterdata.domain.ConversionView;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.LocationService;
import de.tiktak.grocman.masterdata.domain.LocationView;
import de.tiktak.grocman.masterdata.domain.ProductAmounts;
import de.tiktak.grocman.masterdata.domain.ProductBarcodeService;
import de.tiktak.grocman.masterdata.domain.ProductBehaviour;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductGroupService;
import de.tiktak.grocman.masterdata.domain.ProductGroupView;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.ProductPictureService;
import de.tiktak.grocman.masterdata.domain.ProductService;
import de.tiktak.grocman.masterdata.domain.ProductSync;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import de.tiktak.grocman.masterdata.domain.StoreService;
import de.tiktak.grocman.masterdata.domain.StoreView;
import de.tiktak.grocman.masterdata.domain.StoredProduct;
import de.tiktak.grocman.masterdata.domain.UnitConversionService;
import de.tiktak.grocman.masterdata.domain.UnitDraft;
import de.tiktak.grocman.masterdata.domain.UnitFilter;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.masterdata.domain.UnitView;
import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import de.tiktak.grocman.stock.persistence.IdempotencyRecordRepository;
import de.tiktak.grocman.stock.persistence.StockBookingRepository;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import de.tiktak.grocman.stock.persistence.StockTransactionRepository;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * What the tests of the import from the recorded Grocy share. A run is about the whole installation, so they have a
 * database of their own, installed in German like the recorded household; every test begins with the shipped records
 * only.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "grocman.installation.language=de")
@ContextConfiguration(initializers = ImportTestBase.ImportDatabase.class)
@Import({TestUsers.class, FakeGrocy.class})
abstract class ImportTestBase {

    /** The database of this test only. */
    public static class ImportDatabase extends TestDatabaseInitializer {

        public ImportDatabase() {
            super("grocman_importing");
        }
    }

    static final String CONNECTION = "/api/v1/imports/grocy/connection";
    static final String PREVIEW = "/api/v1/imports/grocy/preview";
    static final String RUN = "/api/v1/imports/grocy/run";
    static final String RUNS = "/api/v1/imports/runs";
    static final String UNITS = "quantity_units";
    static final String CONVERSIONS = "quantity_unit_conversions";
    static final String LOCATIONS = "locations";
    static final String GROUPS = "product_groups";
    static final String STORES = "shopping_locations";
    static final String PRODUCTS = "products";
    static final String STOCK = "stock";
    static final String BARCODES = "product_barcodes";
    static final String OTHER = "http://other.example.org";
    static final String CHANGED = "SOURCE_ADDRESS_CHANGED";
    static final String MIXED = "SOURCE_ADDRESSES_MIXED";
    /** Numbers of {@link #basicUnits} in Grocy. */
    static final long GRAM = 1;
    static final long PACK = 2;
    static final long PIECE = 3;
    static final long KILO = 4;

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers users;
    @Autowired
    FakeGrocy grocy;
    @MockitoSpyBean
    UnitService units;
    @Autowired
    UnitConversionService conversions;
    @Autowired
    LocationService locations;
    @Autowired
    StoreService stores;
    @Autowired
    ProductGroupService groups;
    @Autowired
    ProductService productService;
    @MockitoSpyBean
    ProductSync productSync;
    @MockitoSpyBean
    BarcodeSync barcodeSync;
    @Autowired
    ProductBarcodeService barcodeService;
    @MockitoSpyBean
    ProductPictureService pictureService;
    @Autowired
    StockBookingRepository stockBookings;
    @Autowired
    StockEntryRepository stockEntries;
    @Autowired
    StockTransactionRepository stockTransactions;
    @Autowired
    IdempotencyRecordRepository answeredBookings;
    @Autowired
    ImportMappingRepository mappings;
    @Autowired
    ImportAnswerRepository answerRows;
    @Autowired
    ImportRunRepository runs;
    @Autowired
    ImportRunMessageRepository messages;
    @Autowired
    ImportRunLog runLog;
    @Autowired
    ImportRunner runner;
    @Autowired
    GrocyAccess access;
    @Autowired
    ImportStages allStages;
    @Autowired
    StageReader reader;
    @Autowired
    ImportMappings origins;
    @Autowired
    RememberedAnswers rememberedAnswers;
    @Autowired
    PlatformTransactionManager transactions;
    @Autowired
    EntityManager entityManager;
    @Autowired
    EntityManagerFactory entityManagerFactory;
    @Autowired
    List<ImportStage> stages;
    @Autowired
    Map<String, SmartInitializingSingleton> startUp;
    @Autowired
    SettingRepository settingRows;
    @Autowired
    SettingsService settings;
    @MockitoSpyBean
    ProductGroupAdapter groupAdapter;

    static Map<Long, UnitDraft> shippedUnits;
    static List<ConversionDraft> shippedConversions;
    AuthenticatedUser admin;
    /** What the next preview or run is asked for. */
    List<ImportScope> scope = List.of(ImportScope.MASTER_DATA);

    @BeforeEach
    void onlyShippedRecords() throws Exception {
        grocy.reset();
        await().until(() -> runs.findByStatus(ImportRunStatus.RUNNING).isEmpty());
        messages.deleteAll();
        runs.deleteAll();
        mappings.deleteAll();
        answerRows.deleteAll();
        if (shippedUnits == null) {
            shippedUnits = allUnits().stream().collect(Collectors.toMap(UnitView::id, ImportTestBase::draft));
            shippedConversions = allConversions().stream().map(view -> new ConversionDraft(view.fromUnit().id(),
                    view.toUnit().id(), view.factor(), view.note())).toList();
        }
        deleteStock();
        deleteProducts();
        allConversions().forEach(view -> conversions.delete(view.id(), view.version()));
        for (UnitView unit : allUnits()) {
            UnitDraft shipped = shippedUnits.get(unit.id());
            if (shipped == null) {
                units.delete(unit.id(), unit.version());
            } else {
                units.update(unit.id(), unit.version(), shipped);
            }
        }
        shippedConversions.forEach(conversions::createGlobal);
        allLocations().forEach(view -> locations.delete(view.id(), view.version()));
        allStores().forEach(view -> stores.delete(view.id(), view.version()));
        allGroups().forEach(view -> groups.delete(view.id(), view.version()));
        admin = users.existing(Permission.SETTINGS_ADMIN);
        connect(FakeGrocy.ADDRESS + "/", FakeGrocy.KEY);
    }

    /** A transaction and its reversal refer to each other and stay, without rows. */
    void deleteStock() {
        stockBookings.deleteAllInBatch();
        stockEntries.deleteAllInBatch();
        answeredBookings.deleteAllInBatch();
    }

    /** Children before their parents; their conversions go with them. */
    private void deleteProducts() {
        List<StoredProduct> all = storedProducts();
        Stream.concat(all.stream().filter(product -> product.draft().links().parentProductId() != null),
                all.stream().filter(product -> product.draft().links().parentProductId() == null))
                .forEach(product -> productService.delete(product.id(), product.version()));
    }

    List<StoredProduct> storedProducts() {
        return read(productSync::findAll);
    }

    /** Reads what only a caller with a transaction can read. */
    <T> List<T> read(Supplier<List<T>> all) {
        return Objects.requireNonNull(new TransactionTemplate(transactions).execute(status -> all.get()));
    }

    static UnitDraft draft(UnitView view) {
        return new UnitDraft(view.name(), view.namePlural(), view.abbreviation(), view.kind(), view.decimals(),
                view.description(), view.active());
    }

    List<UnitView> allUnits() {
        return MasterRecords.all(page -> units.list(new UnitFilter(null, null, null), page));
    }

    List<ConversionView> allConversions() {
        return MasterRecords.all(page -> conversions.list(
                new ConversionFilter(null, ConversionScope.GLOBAL, null, null), page));
    }

    List<LocationView> allLocations() {
        return MasterRecords.all(page -> locations.list(null, null, null, page));
    }

    List<StoreView> allStores() {
        return MasterRecords.all(page -> stores.list(null, null, page));
    }

    List<ProductGroupView> allGroups() {
        return MasterRecords.all(page -> groups.list(null, null, page));
    }

    UnitView unit(String name) {
        return allUnits().stream().filter(view -> view.name().equals(name)).findFirst().orElseThrow();
    }

    LocationView location(String name) {
        return allLocations().stream().filter(view -> view.name().equals(name)).findFirst().orElseThrow();
    }

    List<BigDecimal> factors(String from, String to) {
        return allConversions().stream()
                .filter(view -> view.fromUnit().name().equals(from) && view.toUnit().name().equals(to))
                .map(ConversionView::factor).toList();
    }

    // --- The API ----------------------------------------------------------------------------------------------------

    void connect(String address, String key) throws Exception {
        settingRows.deleteAll(settingRows.findAll().stream()
                .filter(row -> row.getSettingKey().startsWith("import.")).toList());
        settings.loadAtStart();
        List<Map<String, Object>> entries = new ArrayList<>();
        if (address != null) {
            entries.add(entry("import.grocyAddress", address));
        }
        if (key != null) {
            entries.add(entry("import.grocyApiKey", key));
        }
        send(put("/api/v1/settings"), Map.of("settings", entries)).andExpect(status().isOk());
    }

    static Map<String, Object> entry(String key, Object value) {
        Map<String, Object> entry = new HashMap<>();
        entry.put("key", key);
        entry.put("value", value);
        entry.put("version", null);
        return entry;
    }

    ResultActions send(MockHttpServletRequestBuilder request, Object body) throws Exception {
        return mvc.perform(request.with(TestUsers.as(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    JsonNode read(ResultActions answer) throws Exception {
        return json.readTree(answer.andReturn().getResponse().getContentAsByteArray());
    }

    Map<String, Object> body(ImportBehaviour behaviour) {
        return new HashMap<>(Map.of("scope", scope, "behaviour", behaviour));
    }

    JsonNode preview(ImportBehaviour behaviour) throws Exception {
        return read(send(post(PREVIEW), body(behaviour)).andExpect(status().isOk()));
    }

    /** The proposals of the preview, with an answer for every question that has none. */
    Map<String, String> proposals() throws Exception {
        return answersOf(preview(ImportBehaviour.UPDATE));
    }

    static Map<String, String> answersOf(JsonNode preview) {
        Map<String, String> answers = new LinkedHashMap<>();
        for (JsonNode question : preview.path("questions")) {
            String key = question.path("key").asString();
            answers.put(key, question.path("proposal").asString("?" + answers.size()));
        }
        return answers;
    }

    static List<Map<String, String>> asList(Map<String, String> answers) {
        return answers.entrySet().stream().map(answer -> Map.of("key", answer.getKey(), "answer", answer.getValue()))
                .toList();
    }

    long start(ImportBehaviour behaviour, Map<String, String> answers) throws Exception {
        return begun(behaviour, answers).path("id").asLong();
    }

    /** The answer to the start: the run as it is by then, so a short one can be finished already. */
    JsonNode begun(ImportBehaviour behaviour, Map<String, String> answers) throws Exception {
        Map<String, Object> body = body(behaviour);
        body.put("answers", asList(answers));
        return read(send(post(RUN), body).andExpect(status().isAccepted()));
    }

    JsonNode run(long id) throws Exception {
        return read(mvc.perform(get(RUNS + "/" + id).with(TestUsers.as(admin))).andExpect(status().isOk()));
    }

    JsonNode finished(long id) throws Exception {
        await().atMost(60, TimeUnit.SECONDS).until(() -> !"RUNNING".equals(run(id).path("status").asString()));
        return run(id);
    }

    JsonNode imported(ImportBehaviour behaviour, Map<String, String> answers) throws Exception {
        return finished(start(behaviour, answers));
    }

    JsonNode log(long id, String language) throws Exception {
        return read(mvc.perform(get(RUNS + "/" + id + "/messages").with(TestUsers.as(admin))
                .header(HttpHeaders.ACCEPT_LANGUAGE, language)).andExpect(status().isOk())).path("content");
    }

    List<String> codes(JsonNode run) throws Exception {
        return codesOf(log(run.path("id").asLong(), "en"));
    }

    static List<String> codesOf(JsonNode notices) {
        List<String> codes = new ArrayList<>();
        notices.forEach(notice -> codes.add(notice.path("code").asString()));
        return codes;
    }

    /** {@code read created updated unchanged skipped failed} of one kind. */
    static String counts(JsonNode stages, ImportEntity entity) {
        for (JsonNode stage : stages.path("stages")) {
            for (JsonNode count : stage.path("counts")) {
                if (count.path("entity").asString().equals(entity.name())) {
                    return List.of("read", "created", "updated", "unchanged", "skipped", "failed").stream()
                            .map(name -> count.path(name).asString()).collect(Collectors.joining(" "));
                }
            }
        }
        throw new AssertionError(entity);
    }

    JsonNode question(JsonNode preview, String key) {
        for (JsonNode question : preview.path("questions")) {
            if (question.path("key").asString().equals(key)) {
                return question;
            }
        }
        throw new AssertionError("No question " + key);
    }

    void onlyTables(String... kept) {
        List<String> all = new ArrayList<>(List.of(UNITS, CONVERSIONS, LOCATIONS, STORES, GROUPS, PRODUCTS,
                BARCODES, STOCK));
        all.removeAll(List.of(kept));
        all.forEach(grocy::clear);
    }

    void units(String... names) {
        onlyTables();
        for (int index = 0; index < names.length; index++) {
            grocy.add(UNITS, index + 1L, "{\"name\":\"" + names[index] + "\",\"name_plural\":\"" + names[index]
                    + "\",\"active\":1}");
        }
    }

    void conversion(long id, long from, long to, String factor) {
        grocy.add(CONVERSIONS, id, "{\"from_qu_id\":" + from + ",\"to_qu_id\":" + to + ",\"factor\":" + factor
                + ",\"product_id\":null}");
    }

    ImportMapping mappingOf(ImportEntity entity, long number) {
        return mappings.findBySourceAndEntity(ImportSource.GROCY, entity).stream()
                .filter(mapping -> mapping.getExternalId().equals(Long.toString(number))).findFirst().orElseThrow();
    }

    /** Of a whole run, without the requests that ask for its progress. */
    long statementsOfRun(ImportBehaviour behaviour, Map<String, String> answers) {
        return statementsOf(() -> {
            runner.start(new ImportRequest(java.util.Set.copyOf(scope), behaviour, answers));
            await().atMost(120, TimeUnit.SECONDS).until(runner::isIdle);
        });
    }

    /**
     * Without those that fetch the next ids of a sequence: when that is due depends on how many ids every test before
     * this one has used, so the same run would cost one or two more now and then. They are limited here instead, by
     * what the action creates ({@link BlocksOfIds#requireInBlocks}).
     */
    long statementsOf(Runnable action) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        BlocksOfIds blocks = new BlocksOfIds();
        statistics.setStatisticsEnabled(true);
        blocks.watch();
        try {
            statistics.clear();
            action.run();
            blocks.requireInBlocks(statistics);
            return statistics.getPrepareStatementCount() - blocks.fetched.values().stream().mapToLong(count -> count)
                    .sum();
        } finally {
            blocks.unwatch();
            statistics.setStatisticsEnabled(false);
        }
    }

    /** Counts the statements that ask a sequence for ids, on every database, in the log of Hibernate. */
    private static final class BlocksOfIds extends AppenderBase<ILoggingEvent> {

        private static final Pattern NEXT_IDS = Pattern.compile(
                "select (?:next value for|nextval ?\\()[ '\"`]*(\\w+)[^,]*", Pattern.CASE_INSENSITIVE);
        /** The increment of every sequence ({@code BaseEntity}). */
        private static final long IDS_PER_STATEMENT = 50;

        private final Logger sql = (Logger) LoggerFactory.getLogger("org.hibernate.SQL");
        private final Level level = sql.getLevel();
        private final boolean additive = sql.isAdditive();
        /** Statements by the name of the sequence. */
        private final Map<String, Long> fetched = new ConcurrentHashMap<>();

        private void watch() {
            setContext(sql.getLoggerContext());
            start();
            sql.setAdditive(false);
            sql.setLevel(Level.DEBUG);
            sql.addAppender(this);
        }

        private void unwatch() {
            sql.detachAppender(this);
            sql.setLevel(level);
            sql.setAdditive(additive);
            stop();
        }

        /**
         * Q-NF-1: ids come in blocks, never one by one. However many ids of the block before are left, n new records
         * of a table need at most n / 50, rounded up, further blocks: with none left exactly that many, else as many or
         * one less. One more is spare: the first record of a table in this JVM fetches two blocks, because the pooled
         * ids of Hibernate reach up to the number the second one gives. So the limit holds whatever ran before.
         */
        private void requireInBlocks(Statistics statistics) {
            Map<String, Long> created = Stream.of(statistics.getEntityNames()).collect(Collectors.toMap(
                    BlocksOfIds::sequenceOf, name -> statistics.getEntityStatistics(name).getInsertCount()));
            fetched.forEach((sequence, statements) -> {
                long records = created.getOrDefault(sequence, 0L);
                long blocks = (records + IDS_PER_STATEMENT - 1) / IDS_PER_STATEMENT;
                assertThat(statements).as("statements that fetch ids of %s for %s new records", sequence, records)
                        .isLessThanOrEqualTo(records == 0 ? 0 : blocks + 1);
            });
        }

        /** {@code …ImportMapping}: {@code import_mapping_seq}. */
        private static String sequenceOf(String entityName) {
            return entityName.substring(entityName.lastIndexOf('.') + 1).replaceAll("(?<=[a-z0-9])(?=[A-Z])", "_")
                    .toLowerCase(Locale.ROOT) + "_seq";
        }

        @Override
        protected void append(ILoggingEvent statement) {
            Matcher nextIds = NEXT_IDS.matcher(statement.getFormattedMessage().strip());
            if (nextIds.matches()) {
                fetched.merge(nextIds.group(1).toLowerCase(Locale.ROOT), 1L, Long::sum);
            }
        }
    }

    // --- Products ---------------------------------------------------------------------------------------------------

    /** Four units GrocMan ships, so that nothing is asked. */
    void basicUnits() {
        units("Gramm", "Packung", "Stück", "Kilogramm");
    }

    StoredProduct product(String name) {
        return storedProducts().stream().filter(product -> product.draft().name().equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError(name));
    }

    JsonNode update() throws Exception {
        return imported(ImportBehaviour.UPDATE, Map.of());
    }

    /** The messages of one code: the number of the record and its text. */
    List<String> said(JsonNode run, String code) throws Exception {
        List<String> found = new ArrayList<>();
        for (JsonNode message : log(run.path("id").asLong(), "en")) {
            if (message.path("code").asString().equals(code)) {
                found.add(message.path("externalId").asString("-") + ": " + message.path("text").asString());
            }
        }
        return found;
    }

    /** What the messages of one code call the records they are about. */
    List<String> namedIn(JsonNode run, String code) throws Exception {
        return log(run.path("id").asLong(), "en").valueStream()
                .filter(message -> message.path("code").asString().equals(code))
                .map(message -> message.path("recordName").asString()).toList();
    }

    /** By hand, after the import has read the products and before it saves them. */
    void createdMeanwhile(String name) {
        ProductSync target = AopTestUtils.getUltimateTargetObject(productSync);
        doAnswer(call -> {
            CompletableFuture.runAsync(() -> create(name, "Gramm")).join();
            return call.callRealMethod();
        }).doCallRealMethod().when(target).save(any(), any(), any());
    }

    StoredProduct change(String name, UnaryOperator<ProductDraft> change) {
        StoredProduct product = product(name);
        ProductDraft draft = change.apply(product.draft());
        productService.update(product.id(), product.version(), draft);
        return product(draft.name());
    }

    long create(String name, String unit) {
        ProductLinks links = new ProductLinks(null, null, unit(unit).id(), null, null, null, null, null, null);
        return productService.create(new ProductDraft(name, "mine", ProductKind.FOOD, null, true, links,
                ProductBehaviour.DEFAULT, new ProductAmounts(null, null, null), new ShelfLife(DueType.BEST_BEFORE,
                        false, null, null, null, null, ChillMode.NONE, null), null, List.of()), false).id();
    }

    static ProductDraft withLinks(ProductDraft draft, ProductLinks links) {
        return new ProductDraft(draft.name(), draft.description(), draft.kind(), draft.labelText(), draft.active(),
                links, draft.behaviour(), draft.amounts(), draft.shelfLife(), draft.nutrition(), draft.keyIds());
    }

    void productConversion(long id, long product, long from, long to, String factor) {
        grocy.add(CONVERSIONS, id, "{\"from_qu_id\":" + from + ",\"to_qu_id\":" + to + ",\"factor\":" + factor
                + ",\"product_id\":" + product + "}");
    }

    static void requireAmount(BigDecimal amount, String expected) {
        assertThat(amount).isEqualByComparingTo(expected);
    }

    // --- Records of two addresses (FM-IMP-1, D84 r) ------------------------------------------------------------------

    void connectTo(String address) throws Exception {
        grocy.movesTo(address);
        connect(address, FakeGrocy.KEY);
    }

    /** What the preview and, with {@code run}, the log of a run say about the address. */
    static List<String> aboutAddress(JsonNode notices) {
        return codesOf(notices).stream().filter(List.of(CHANGED, MIXED)::contains).toList();
    }

    List<String> previewed() throws Exception {
        return aboutAddress(preview(ImportBehaviour.UPDATE).path("hints"));
    }

    List<String> logged(JsonNode run) throws Exception {
        return aboutAddress(log(run.path("id").asLong(), "en"));
    }
}
