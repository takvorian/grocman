package de.tiktak.grocman.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import de.tiktak.grocman.barcode.domain.LookupFailure;
import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.domain.UnitKind;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.importing.persistence.ImportAnswerRepository;
import de.tiktak.grocman.importing.persistence.ImportMappingRepository;
import de.tiktak.grocman.importing.persistence.ImportRunMessageRepository;
import de.tiktak.grocman.importing.persistence.ImportRunRepository;
import de.tiktak.grocman.masterdata.domain.ConversionDraft;
import de.tiktak.grocman.masterdata.domain.ConversionFilter;
import de.tiktak.grocman.masterdata.domain.ConversionScope;
import de.tiktak.grocman.masterdata.domain.ConversionView;
import de.tiktak.grocman.masterdata.domain.LocationDraft;
import de.tiktak.grocman.masterdata.domain.LocationService;
import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.masterdata.domain.LocationView;
import de.tiktak.grocman.masterdata.domain.ProductGroupDraft;
import de.tiktak.grocman.masterdata.domain.ProductGroupService;
import de.tiktak.grocman.masterdata.domain.ProductGroupView;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.StoreDraft;
import de.tiktak.grocman.masterdata.domain.StoreService;
import de.tiktak.grocman.masterdata.domain.StoreView;
import de.tiktak.grocman.masterdata.domain.UnitConversionService;
import de.tiktak.grocman.masterdata.domain.UnitDraft;
import de.tiktak.grocman.masterdata.domain.UnitFilter;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.masterdata.domain.UnitView;
import de.tiktak.grocman.security.domain.AuthenticatedUser;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.setting.domain.StoredSetting;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import de.tiktak.grocman.testsupport.TestUsers;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The import of the basic master data from the recorded Grocy (FM-IMP-1, FM-IMP-2, FM-IMP-3, FM-IMP-5, W26.2 to W26.4),
 * through the API. A run is about the whole installation, so these tests have a database of their own, installed in
 * German like the recorded household; every test begins with the shipped records only.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "grocman.installation.language=de")
@ContextConfiguration(initializers = GrocyImportIT.ImportDatabase.class)
@Import({TestUsers.class, FakeGrocy.class})
class GrocyImportIT {

    /** The database of this test only. */
    public static class ImportDatabase extends TestDatabaseInitializer {

        public ImportDatabase() {
            super("grocman_importing");
        }
    }

    private static final String CONNECTION = "/api/v1/imports/grocy/connection";
    private static final String PREVIEW = "/api/v1/imports/grocy/preview";
    private static final String RUN = "/api/v1/imports/grocy/run";
    private static final String RUNS = "/api/v1/imports/runs";
    private static final String UNITS = "quantity_units";
    private static final String CONVERSIONS = "quantity_unit_conversions";
    private static final String LOCATIONS = "locations";
    private static final String GROUPS = "product_groups";
    private static final String STORES = "shopping_locations";
    private static final int FEW = 5;
    private static final int MANY = 105;
    private static final int BATCHES_AND_BLOCKS = 12;
    private static final int BLOCKS_PER_RUN = 4;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private TestUsers users;
    @Autowired
    private FakeGrocy grocy;
    @Autowired
    private UnitService units;
    @Autowired
    private UnitConversionService conversions;
    @Autowired
    private LocationService locations;
    @Autowired
    private StoreService stores;
    @Autowired
    private ProductGroupService groups;
    @Autowired
    private ImportMappingRepository mappings;
    @Autowired
    private ImportAnswerRepository answerRows;
    @Autowired
    private ImportRunRepository runs;
    @Autowired
    private ImportRunMessageRepository messages;
    @Autowired
    private ImportRunLog runLog;
    @Autowired
    private ImportRunner runner;
    @Autowired
    private GrocyAccess access;
    @Autowired
    private ImportStages allStages;
    @Autowired
    private StageReader reader;
    @Autowired
    private ImportMappings origins;
    @Autowired
    private RememberedAnswers rememberedAnswers;
    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private EntityManagerFactory entityManagerFactory;
    @Autowired
    private List<ImportStage> stages;
    @Autowired
    private Map<String, SmartInitializingSingleton> startUp;
    @Autowired
    private SettingRepository settingRows;
    @Autowired
    private SettingsService settings;
    @MockitoSpyBean
    private ProductGroupAdapter groupAdapter;

    private static Map<Long, UnitDraft> shippedUnits;
    private static List<ConversionDraft> shippedConversions;
    private AuthenticatedUser admin;

    @BeforeEach
    void onlyShippedRecords() throws Exception {
        grocy.reset();
        await().until(() -> runs.findByStatus(ImportRunStatus.RUNNING).isEmpty());
        messages.deleteAll();
        runs.deleteAll();
        mappings.deleteAll();
        answerRows.deleteAll();
        if (shippedUnits == null) {
            shippedUnits = allUnits().stream().collect(Collectors.toMap(UnitView::id, GrocyImportIT::draft));
            shippedConversions = allConversions().stream().map(view -> new ConversionDraft(view.fromUnit().id(),
                    view.toUnit().id(), view.factor(), view.note())).toList();
        }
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

    private static UnitDraft draft(UnitView view) {
        return new UnitDraft(view.name(), view.namePlural(), view.abbreviation(), view.kind(), view.decimals(),
                view.description(), view.active());
    }

    private List<UnitView> allUnits() {
        return MasterRecords.all(page -> units.list(new UnitFilter(null, null, null), page));
    }

    private List<ConversionView> allConversions() {
        return MasterRecords.all(page -> conversions.list(
                new ConversionFilter(null, ConversionScope.GLOBAL, null, null), page));
    }

    private List<LocationView> allLocations() {
        return MasterRecords.all(page -> locations.list(null, null, null, page));
    }

    private List<StoreView> allStores() {
        return MasterRecords.all(page -> stores.list(null, null, page));
    }

    private List<ProductGroupView> allGroups() {
        return MasterRecords.all(page -> groups.list(null, null, page));
    }

    private UnitView unit(String name) {
        return allUnits().stream().filter(view -> view.name().equals(name)).findFirst().orElseThrow();
    }

    private LocationView location(String name) {
        return allLocations().stream().filter(view -> view.name().equals(name)).findFirst().orElseThrow();
    }

    private List<BigDecimal> factors(String from, String to) {
        return allConversions().stream()
                .filter(view -> view.fromUnit().name().equals(from) && view.toUnit().name().equals(to))
                .map(ConversionView::factor).toList();
    }

    // --- The API ----------------------------------------------------------------------------------------------------

    private void connect(String address, String key) throws Exception {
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

    private static Map<String, Object> entry(String key, Object value) {
        Map<String, Object> entry = new HashMap<>();
        entry.put("key", key);
        entry.put("value", value);
        entry.put("version", null);
        return entry;
    }

    private ResultActions send(MockHttpServletRequestBuilder request, Object body) throws Exception {
        return mvc.perform(request.with(TestUsers.as(admin)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private JsonNode read(ResultActions answer) throws Exception {
        return json.readTree(answer.andReturn().getResponse().getContentAsByteArray());
    }

    private static Map<String, Object> body(ImportBehaviour behaviour) {
        return new HashMap<>(Map.of("scope", List.of("MASTER_DATA"), "behaviour", behaviour));
    }

    private JsonNode preview(ImportBehaviour behaviour) throws Exception {
        return read(send(post(PREVIEW), body(behaviour)).andExpect(status().isOk()));
    }

    /** The proposals of the preview, with an answer for every question that has none. */
    private Map<String, String> proposals() throws Exception {
        return answersOf(preview(ImportBehaviour.UPDATE));
    }

    private static Map<String, String> answersOf(JsonNode preview) {
        Map<String, String> answers = new LinkedHashMap<>();
        for (JsonNode question : preview.path("questions")) {
            String key = question.path("key").asString();
            answers.put(key, question.path("proposal").asString("?" + answers.size()));
        }
        return answers;
    }

    private static List<Map<String, String>> asList(Map<String, String> answers) {
        return answers.entrySet().stream().map(answer -> Map.of("key", answer.getKey(), "answer", answer.getValue()))
                .toList();
    }

    private long start(ImportBehaviour behaviour, Map<String, String> answers) throws Exception {
        return begun(behaviour, answers).path("id").asLong();
    }

    /** The answer to the start: the run as it is by then, so a short one can be finished already. */
    private JsonNode begun(ImportBehaviour behaviour, Map<String, String> answers) throws Exception {
        Map<String, Object> body = body(behaviour);
        body.put("answers", asList(answers));
        return read(send(post(RUN), body).andExpect(status().isAccepted()));
    }

    private JsonNode run(long id) throws Exception {
        return read(mvc.perform(get(RUNS + "/" + id).with(TestUsers.as(admin))).andExpect(status().isOk()));
    }

    private JsonNode finished(long id) throws Exception {
        await().atMost(60, TimeUnit.SECONDS).until(() -> !"RUNNING".equals(run(id).path("status").asString()));
        return run(id);
    }

    private JsonNode imported(ImportBehaviour behaviour, Map<String, String> answers) throws Exception {
        return finished(start(behaviour, answers));
    }

    private JsonNode log(long id, String language) throws Exception {
        return read(mvc.perform(get(RUNS + "/" + id + "/messages").with(TestUsers.as(admin))
                .header(HttpHeaders.ACCEPT_LANGUAGE, language)).andExpect(status().isOk())).path("content");
    }

    private List<String> codes(JsonNode run) throws Exception {
        return codesOf(log(run.path("id").asLong(), "en"));
    }

    private static List<String> codesOf(JsonNode notices) {
        List<String> codes = new ArrayList<>();
        notices.forEach(notice -> codes.add(notice.path("code").asString()));
        return codes;
    }

    /** {@code read created updated unchanged skipped failed} of one kind. */
    private static String counts(JsonNode stages, ImportEntity entity) {
        for (JsonNode count : stages.path("stages").get(0).path("counts")) {
            if (count.path("entity").asString().equals(entity.name())) {
                return List.of("read", "created", "updated", "unchanged", "skipped", "failed").stream()
                        .map(name -> count.path(name).asString()).collect(Collectors.joining(" "));
            }
        }
        throw new AssertionError(entity);
    }

    private JsonNode question(JsonNode preview, String key) {
        for (JsonNode question : preview.path("questions")) {
            if (question.path("key").asString().equals(key)) {
                return question;
            }
        }
        throw new AssertionError("No question " + key);
    }

    private void onlyTables(String... kept) {
        List<String> all = new ArrayList<>(List.of(UNITS, CONVERSIONS, LOCATIONS, STORES, GROUPS));
        all.removeAll(List.of(kept));
        all.forEach(grocy::clear);
    }

    // --- Connection (W26.2) -----------------------------------------------------------------------------------------

    @Test // W26.2, FM-IMP-2
    void connection_ok() throws Exception {
        send(post(CONNECTION), Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OK"))
                .andExpect(jsonPath("$.version").value("4.8.0"))
                .andExpect(jsonPath("$.releaseDate").value("2026-12-18"))
                .andExpect(jsonPath("$.timeZone").value("Europe/Berlin"))
                .andExpect(jsonPath("$.newerThanTested").value(false))
                .andExpect(jsonPath("$.httpStatus").doesNotExist());
    }

    @Test // W26.2: what is only shown may be missing
    void connection_withoutTimeZoneAndDate_isOk() throws Exception {
        grocy.answers(FakeGrocy.INFO, 200, "{\"grocy_version\":{\"Version\":\"4.9.1\",\"ReleaseDate\":\"soon\"}}");
        grocy.answers("/api/system/time", 500, "");

        send(post(CONNECTION), Map.of()).andExpect(jsonPath("$.status").value("OK"))
                .andExpect(jsonPath("$.newerThanTested").value(true))
                .andExpect(jsonPath("$.releaseDate").doesNotExist())
                .andExpect(jsonPath("$.timeZone").doesNotExist());
    }

    private interface Action {
        void run() throws Exception;
    }

    /** What the application itself logs meanwhile, with the exceptions; not what a test prints about its requests. */
    private static String logOf(Action action) throws Exception {
        Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        ListAppender<ILoggingEvent> events = new ListAppender<>();
        events.start();
        root.addAppender(events);
        try {
            action.run();
        } finally {
            root.detachAppender(events);
        }
        return List.copyOf(events.list).stream().map(event -> event.getFormattedMessage() + "\n"
                + (event.getThrowableProxy() == null ? "" : ThrowableProxyUtil.asString(event.getThrowableProxy())))
                .collect(Collectors.joining("\n"));
    }

    @Test // W26.2, Q-SEC-9: every failed check is a result, and the key is nowhere
    void connection_failures() throws Exception {
        assertThat(logOf(this::requireFailures)).doesNotContain(FakeGrocy.KEY).doesNotContain("WrongKey4711");
    }

    private void requireFailures() throws Exception {
        connect(null, null);
        requireStatus("NO_ADDRESS");
        connect(FakeGrocy.ADDRESS, null);
        requireStatus("NO_KEY");
        connect(FakeGrocy.ADDRESS, "key with space");
        requireStatus("KEY_UNUSABLE");
        connect(FakeGrocy.ADDRESS, "WrongKey4711");
        requireStatus("ACCESS_REFUSED").andExpect(jsonPath("$.httpStatus").value(401));
        connect("http://other.example.org", FakeGrocy.KEY);
        requireStatus("UNREACHABLE").andExpect(jsonPath("$.httpStatus").doesNotExist());
        connect(FakeGrocy.ADDRESS, FakeGrocy.KEY);
        grocy.answers(FakeGrocy.INFO, 200, "");
        requireStatus("NOT_GROCY");
        grocy.answers(FakeGrocy.INFO, 302, "");
        requireStatus("REDIRECTED").andExpect(jsonPath("$.httpStatus").value(302));
        grocy.hasVersion("3.3.2");
        requireStatus("VERSION_NOT_SUPPORTED").andExpect(jsonPath("$.version").value("3.3.2"));
        grocy.hasVersion("unknown");
        requireStatus("VERSION_NOT_SUPPORTED").andExpect(jsonPath("$.version").doesNotExist());
    }

    private ResultActions requireStatus(String expected) throws Exception {
        ResultActions answer = send(post(CONNECTION), Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(expected));
        assertThat(answer.andReturn().getResponse().getContentAsString()).doesNotContain(FakeGrocy.KEY);
        return answer;
    }

    @ParameterizedTest // FM-SET, W26.2: only complete web addresses are stored
    @CsvSource({"grocy.example.org", "ftp://grocy.example.org", "https://user:pw@grocy.example.org",
        "https://grocy.example.org/?a=1", "https://grocy.example.org/#a", "https://gröcy.example.org",
        "https://", "http://a b", "http://grocy.example.org:0", "http://grocy.example.org:65536",
        "http://grocman-grocy:99999", "http://grocy.example.org:99999999999", "http://my_grocy", "http:///grocy",
        "http://[::1", "http://[fe80::1%25eth0]", "http://a%20b", "http://grocy.example.org/%zz", "http:grocy"})
    void address_mustBeComplete(String address) throws Exception {
        connect(null, null);

        send(put("/api/v1/settings"), Map.of("settings", List.of(entry("import.grocyAddress", address))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_WEB_ADDRESS_INVALID));
    }

    @ParameterizedTest // FM-SET, W26.2: scheme and host are stored in one way only, the path as entered
    @CsvSource({"HTTP://Grocman-Grocy,http://grocman-grocy", "https://GROCY.example.org:443/Home/,"
            + "https://grocy.example.org/Home/", "http://[2001:DB8::1]:80,http://[2001:db8::1]",
        "http://grocy.example.org:80,http://grocy.example.org", "https://grocy.example.org:80,"
            + "https://grocy.example.org:80", "http://grocy.example.org:443,http://grocy.example.org:443",
        "http://grocy.example.org:/,http://grocy.example.org/", "http://xn--grcy-6qa.example.org:65535,"
            + "http://xn--grcy-6qa.example.org:65535"})
    void address_isStoredInOneForm(String entered, String stored) throws Exception {
        connect(entered, null);

        assertThat(settings.value(GrocySettings.ADDRESS)).isEqualTo(stored);
        assertThat(settingRows.findAllStored("view.%")).filteredOn(row -> row.key().equals("import.grocyAddress"))
                .extracting(StoredSetting::value).containsExactly(stored);
    }

    @Test // W26.2, API-C: what an earlier version stored and no request can be sent to
    void unusableStoredAddress_isAResultAndNoError() throws Exception {
        connect(FakeGrocy.ADDRESS, FakeGrocy.KEY);
        settingRows.findAll().stream().filter(row -> row.getSettingKey().equals("import.grocyAddress"))
                .forEach(row -> {
                    ReflectionTestUtils.setField(row, "settingValue", "http://grocman-grocy:99999");
                    settingRows.save(row);
                });
        settings.loadAtStart();

        requireStatus("NO_ADDRESS");
        requireRefused(ErrorCodes.GROCY_NOT_CONFIGURED);
        connect(FakeGrocy.ADDRESS, FakeGrocy.KEY);
        grocy.fails(FakeGrocy.INFO, LookupFailure.ADDRESS_REFUSED);
        requireStatus("ADDRESS_REFUSED");
        requireRefused(ErrorCodes.GROCY_NOT_READABLE);
    }

    @Test // Q-SEC-9: the stored key does not follow to another address
    void key_isBoundToTheAddress() throws Exception {
        Map<String, Object> moved = entry("import.grocyAddress", "http://other.example.org");
        moved.put("version", 0);

        mvc.perform(get("/api/v1/settings").with(TestUsers.as(admin)))
                .andExpect(jsonPath("$[?(@.key == 'import.grocyApiKey')].destinationKeys[0]")
                        .value("import.grocyAddress"))
                .andExpect(jsonPath("$[?(@.key == 'import.grocyApiKey')].value").doesNotExist());
        send(put("/api/v1/settings"), Map.of("settings", List.of(moved))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_STORED_SECRET_BOUND));
    }

    @Test // Q-SEC-9, FM-SET: an address stored with the port its scheme means anyway is the same address without it
    void addressStoredWithTheDefaultPort_isTheSameAddress() throws Exception {
        connect(FakeGrocy.ADDRESS, FakeGrocy.KEY);
        settingRows.findAll().stream().filter(row -> row.getSettingKey().equals("import.grocyAddress"))
                .forEach(row -> {
                    ReflectionTestUtils.setField(row, "settingValue", FakeGrocy.ADDRESS.replace(".org/", ".org:80/"));
                    settingRows.save(row);
                });
        settings.loadAtStart();
        long version = settingRows.findAll().stream()
                .filter(row -> row.getSettingKey().equals("import.grocyAddress")).findFirst().orElseThrow()
                .getVersion();
        Map<String, Object> entry = entry("import.grocyAddress", FakeGrocy.ADDRESS);
        entry.put("version", version);

        assertThat(settings.value(GrocySettings.ADDRESS)).isEqualTo(FakeGrocy.ADDRESS);
        send(put("/api/v1/settings"), Map.of("settings", List.of(entry))).andExpect(status().isOk());

        assertThat(settings.secret(GrocySettings.API_KEY)).contains(FakeGrocy.KEY); // not led to another server
        assertThat(settingRows.findAllStored("view.%")).filteredOn(row -> row.key().equals("import.grocyAddress"))
                .extracting(StoredSetting::value).containsExactly(FakeGrocy.ADDRESS);
    }

    @Test // FM-IMP-2: without a usable Grocy neither preview nor run begins
    void unusableGrocy_refusesPreviewAndRun() throws Exception {
        grocy.hasVersion("3.3.2");
        requireRefused(ErrorCodes.GROCY_VERSION_NOT_SUPPORTED);
        grocy.answers(FakeGrocy.INFO, 401, "");
        requireRefused(ErrorCodes.GROCY_NOT_READABLE);
        connect(FakeGrocy.ADDRESS, null);
        requireRefused(ErrorCodes.GROCY_NOT_CONFIGURED);

        assertThat(runs.count()).isZero();
    }

    private void requireRefused(String code) throws Exception {
        for (String path : List.of(PREVIEW, RUN)) {
            send(post(path), body(ImportBehaviour.UPDATE)).andExpect(status().is(422))
                    .andExpect(jsonPath("$.code").value(code));
        }
    }

    // --- Preview (W26.3) --------------------------------------------------------------------------------------------

    @Test // W26.3, FM-IMP-3: the recorded household; nothing is changed
    void preview_countsAndAsks() throws Exception {
        JsonNode preview = preview(ImportBehaviour.UPDATE);

        assertThat(preview.path("sourceVersion").asString()).isEqualTo("4.8.0");
        assertThat(counts(preview, ImportEntity.UNIT)).isEqualTo("14 5 0 9 0 0");
        assertThat(counts(preview, ImportEntity.UNIT_CONVERSION)).isEqualTo("3 1 0 2 0 0");
        assertThat(counts(preview, ImportEntity.LOCATION)).isEqualTo("6 6 0 0 0 0");
        assertThat(counts(preview, ImportEntity.STORE)).isEqualTo("5 5 0 0 0 0");
        assertThat(counts(preview, ImportEntity.PRODUCT_GROUP)).isEqualTo("9 9 0 0 0 0");
        assertThat(codesOf(preview.path("hints"))).containsExactly("RECOGNISED_COUNT", "RECOGNISED_COUNT");
        assertThat(preview.path("hints").get(0).path("entity").asString()).isEqualTo("UNIT");
        assertThat(preview.path("hints").get(0).path("arguments").get(0).asString()).isEqualTo("9");
        assertThat(preview.path("hints").get(1).path("entity").asString()).isEqualTo("UNIT_CONVERSION");
        assertThat(preview.path("hints").get(1).path("arguments").get(0).asString()).isEqualTo("2");
        assertThat(preview.path("sourceAddress").asString()).isEqualTo(FakeGrocy.ADDRESS);
        assertThat(preview.has("omittedHints")).isFalse();
        // 5 new units with 3 questions each, the plural of "Netz", 5 locations that are no freezers
        assertThat(preview.path("questions")).hasSize(5 * 3 + 1 + 5);
        assertThat(mappings.count()).isZero();
        assertThat(allLocations()).isEmpty();
        assertThat(runs.count()).isZero();
        assertThat(grocy.requests()).allMatch(request -> request.address().getPath().contains("/api/"));
    }

    @Test // W26.3, FM-IMP-3: proposals
    void preview_proposes() throws Exception {
        JsonNode preview = preview(ImportBehaviour.UPDATE);

        JsonNode kind = question(preview, "UNIT:15:UNIT_KIND"); // Pfund = 500 Gramm: no evidence of a weight
        assertThat(kind.path("proposal").asString()).isEqualTo("PACKAGE");
        assertThat(kind.path("form").asString()).isEqualTo("CHOICE");
        assertThat(kind.path("required").asBoolean()).isTrue();
        assertThat(kind.path("choices")).hasSize(UnitKind.values().length);
        assertThat(question(preview, "UNIT:15:UNIT_DECIMALS").path("proposal").asString()).isEqualTo("1");
        assertThat(question(preview, "UNIT:11:UNIT_KIND").path("proposal").asString()).isEqualTo("PACKAGE");
        JsonNode decimals = question(preview, "UNIT:11:UNIT_DECIMALS");
        assertThat(decimals.path("proposal").asString()).isEqualTo("1");
        assertThat(decimals.path("minimum").asInt()).isZero();
        assertThat(decimals.path("maximum").asInt()).isEqualTo(3);
        JsonNode abbreviation = question(preview, "UNIT:11:UNIT_ABBREVIATION");
        assertThat(abbreviation.path("proposal").asString()).isEqualTo("Kasten");
        assertThat(abbreviation.path("maxLength").asInt()).isEqualTo(20);
        assertThat(question(preview, "UNIT:14:UNIT_PLURAL").path("proposal").asString()).isEqualTo("Netz");
        JsonNode location = question(preview, "LOCATION:2:LOCATION_TYPE");
        assertThat(location.path("proposal").asString()).isEqualTo("NORMAL");
        assertThat(location.path("required").asBoolean()).isFalse();
        assertThat(location.path("recordName").asString()).isEqualTo("Kühlschrank");
    }

    @Test // Q-I18N-1, W26.3: questions, choices and hints in the language of the request
    void preview_speaksTheLanguageOfTheRequest() throws Exception {
        grocy.hasVersion("4.9.0");
        MockHttpServletRequestBuilder request = post(PREVIEW).header(HttpHeaders.ACCEPT_LANGUAGE, "de");

        send(request, body(ImportBehaviour.UPDATE)).andExpect(status().isOk())
                .andExpect(jsonPath("$.hints[0].code").value("GROCY_VERSION_NEWER"))
                .andExpect(jsonPath("$.hints[0].level").value("INFO"))
                .andExpect(jsonPath("$.hints[0].entity").doesNotExist())
                .andExpect(jsonPath("$.hints[0].text").value(
                        "Dieses Grocy hat die Version 4.9.0; geprüft ist GrocMan mit Versionen bis 4.8.0."))
                .andExpect(jsonPath("$.questions[?(@.key == 'UNIT:15:UNIT_KIND')].text")
                        .value("Was für eine Einheit ist das?"))
                .andExpect(jsonPath("$.questions[?(@.key == 'UNIT:15:UNIT_KIND')].choices[0].label")
                        .value("Gewicht"));
    }

    @Test // FM-IMP-3: no abbreviation is proposed that a unit could not have
    void abbreviation_isProposedOnlyWhenPossible() throws Exception {
        onlyTables();
        grocy.add(UNITS, 1, "{\"name\":\"Einmachglas mit Schraubdeckel\",\"name_plural\":\"x\"}");
        grocy.add(UNITS, 2, "{\"name\":\"100\",\"name_plural\":\"x\"}");
        grocy.add(UNITS, 4, "{\"name\":\"Rolle\",\"name_plural\":\"x\"}");
        JsonNode preview = preview(ImportBehaviour.UPDATE);

        for (int id = 1; id <= 2; id++) {
            assertThat(question(preview, "UNIT:" + id + ":UNIT_ABBREVIATION").has("proposal")).isFalse();
        }
        assertThat(question(preview, "UNIT:4:UNIT_ABBREVIATION").path("proposal").asString()).isEqualTo("Rolle");
        imported(ImportBehaviour.UPDATE, answersOf(preview));
        UnitView roll = unit("Rolle");
        units.update(roll.id(), roll.version(),
                new UnitDraft("Rolle", "x", "Strang", UnitKind.PACKAGE, 1, null, true));
        grocy.row(UNITS, 4).put("name", "Spule");
        grocy.add(UNITS, 5, "{\"name\":\"Strang\",\"name_plural\":\"x\"}"); // the abbreviation of what is a spool now
        assertThat(question(preview(ImportBehaviour.UPDATE), "UNIT:5:UNIT_ABBREVIATION").has("proposal")).isFalse();
    }

    // --- Import (FM-IMP-1, FM-IMP-3) --------------------------------------------------------------------------------

    @Test // FM-IMP-1, FM-IMP-3, FM-IMP-5: the recorded household twice, without duplicates
    void household_importedTwice_changesNothingTheSecondTime() throws Exception {
        Map<String, String> answers = proposals();
        answers.put("LOCATION:2:LOCATION_TYPE", "COOLING");
        answers.put("UNIT:14:UNIT_PLURAL", "Netze");
        answers.put("UNIT:13:UNIT_KIND", "COUNT");
        answers.put("UNIT:15:UNIT_KIND", "WEIGHT");
        List<UnitDraft> shipped = allUnits().stream().map(GrocyImportIT::draft).toList();

        JsonNode first = imported(ImportBehaviour.UPDATE, answers);

        assertThat(first.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(first.path("stages").get(0).path("status").asString()).isEqualTo("COMPLETED");
        assertThat(first.path("startedBy").path("id").asLong()).isEqualTo(admin.id());
        assertThat(first.path("sourceVersion").asString()).isEqualTo("4.8.0");
        assertThat(first.path("sourceAddress").asString()).isEqualTo(FakeGrocy.ADDRESS);
        assertThat(first.has("finishedAt")).isTrue();
        assertThat(counts(first, ImportEntity.UNIT)).isEqualTo("14 5 0 9 0 0");
        assertThat(codes(first)).hasSize(9 + 2).containsOnly("RECOGNISED");
        assertThat(allUnits()).extracting(GrocyImportIT::draft).containsAll(shipped); // recognised, never changed
        requireHousehold();
        List<Object> before = everything();
        long mapped = mappings.count();
        assertThat(mapped).isEqualTo(14 + 3 + 6 + 5 + 9);

        assertThat(preview(ImportBehaviour.UPDATE).path("questions")).isEmpty();
        JsonNode second = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(second.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(counts(second, ImportEntity.UNIT)).isEqualTo("14 0 0 14 0 0");
        assertThat(counts(second, ImportEntity.UNIT_CONVERSION)).isEqualTo("3 0 0 3 0 0");
        assertThat(counts(second, ImportEntity.LOCATION)).isEqualTo("6 0 0 6 0 0");
        assertThat(counts(second, ImportEntity.STORE)).isEqualTo("5 0 0 5 0 0");
        assertThat(counts(second, ImportEntity.PRODUCT_GROUP)).isEqualTo("9 0 0 9 0 0");
        assertThat(everything()).isEqualTo(before);
        assertThat(mappings.count()).isEqualTo(mapped);
        JsonNode third = imported(ImportBehaviour.SKIP, Map.of());
        assertThat(counts(third, ImportEntity.UNIT)).isEqualTo("14 0 0 9 5 0");
        assertThat(counts(third, ImportEntity.UNIT_CONVERSION)).isEqualTo("3 0 0 2 1 0");
        assertThat(everything()).isEqualTo(before);
    }

    private List<Object> everything() {
        return List.of(allUnits(), allConversions(), allLocations(), allStores(), allGroups());
    }

    private void requireHousehold() {
        assertThat(unit("Pfund")).satisfies(unit -> {
            assertThat(unit.kind()).isEqualTo(UnitKind.WEIGHT);
            assertThat(unit.active()).isFalse();
            assertThat(unit.abbreviation()).isEqualTo("Pfund");
        });
        assertThat(unit("Netz").namePlural()).isEqualTo("Netze");
        assertThat(unit("Slice").kind()).isEqualTo(UnitKind.COUNT);
        assertThat(unit("Kilogramm")).satisfies(unit -> {
            assertThat(unit.abbreviation()).isEqualTo("kg"); // shipped, recognised by its name
            assertThat(unit.decimals()).isEqualTo(ShippedUnit.KILOGRAM.decimals());
        });
        assertThat(factors("Pfund", "Gramm")).singleElement().satisfies(
                factor -> assertThat(factor).isEqualByComparingTo("500"));
        assertThat(allConversions()).hasSize(shippedConversions.size() + 1);
        assertThat(allLocations()).extracting(LocationView::name, LocationView::type, LocationView::active)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Kühlschrank", LocationType.COOLING, true),
                        org.assertj.core.groups.Tuple.tuple("Gefrierschrank", LocationType.FREEZER, true),
                        org.assertj.core.groups.Tuple.tuple("Vorratskammer", LocationType.NORMAL, true),
                        org.assertj.core.groups.Tuple.tuple("Keller", LocationType.NORMAL, true),
                        org.assertj.core.groups.Tuple.tuple("Spice shelf", LocationType.NORMAL, true),
                        org.assertj.core.groups.Tuple.tuple("Gartenlaube", LocationType.NORMAL, false));
        assertThat(allStores()).hasSize(5).allSatisfy(store -> {
            assertThat(store.logoFileId()).isNull();
            assertThat(store.color()).isEqualTo("#6B7280");
        });
        assertThat(allGroups().stream().sorted(java.util.Comparator.comparingInt(ProductGroupView::sortOrder))
                .map(ProductGroupView::name)).containsExactly("Backwaren", "Getränke", "Grundnahrungsmittel",
                        "Konserven", "Milchprodukte", "Obst & Gemüse", "Spices", "Tiefkühlkost", "Tierbedarf");
    }

    @Test // FM-IMP-1: UPDATE overwrites what Grocy knows, and only that
    void update_keepsWhatGrocyDoesNotKnow() throws Exception {
        imported(ImportBehaviour.UPDATE, proposals());
        LocationView fridge = location("Kühlschrank");
        locations.update(fridge.id(), fridge.version(),
                new LocationDraft("Fridge", "mine", LocationType.COOLING, true));
        UnitView crate = unit("Kasten");
        units.update(crate.id(), crate.version(),
                new UnitDraft("Kasten", "x", "Ka", UnitKind.COUNT, 0, "mine", true));
        StoreView market = allStores().getFirst();
        stores.update(market.id(), market.version(), new StoreDraft(market.name(), null, "#112233", "RECEIPT", true));
        grocy.row(LOCATIONS, 5).put("is_freezer", 1);
        grocy.row(STORES, 1).put("name", "Neuer Markt").put("active", 0);

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(counts(run, ImportEntity.LOCATION)).isEqualTo("6 0 2 4 0 0");
        assertThat(location("Kühlschrank")).satisfies(location -> {
            assertThat(location.id()).isEqualTo(fridge.id());
            assertThat(location.type()).isEqualTo(LocationType.COOLING);
            assertThat(location.description()).isEqualTo("mine"); // Grocy has none, so it replaces none
        });
        assertThat(location("Keller").type()).isEqualTo(LocationType.FREEZER);
        assertThat(unit("Kasten")).satisfies(unit -> {
            assertThat(unit.namePlural()).isEqualTo("Kästen");
            assertThat(unit.description()).isEqualTo("Getränkekasten");
            assertThat(unit.abbreviation()).isEqualTo("Ka");
            assertThat(unit.kind()).isEqualTo(UnitKind.COUNT);
            assertThat(unit.decimals()).isZero();
        });
        assertThat(stores.get(market.id())).satisfies(store -> {
            assertThat(store.name()).isEqualTo("Neuer Markt");
            assertThat(store.active()).isFalse();
            assertThat(store.color()).isEqualTo("#112233");
            assertThat(store.receiptText()).isEqualTo("RECEIPT");
        });
        grocy.row(LOCATIONS, 5).put("is_freezer", 0);
        imported(ImportBehaviour.UPDATE, Map.of());
        assertThat(location("Keller").type()).isEqualTo(LocationType.NORMAL);
    }

    @Test // FM-IMP-1: SKIP leaves mapped records untouched and adds new ones
    void skip_onlyAdds() throws Exception {
        onlyTables(LOCATIONS);
        imported(ImportBehaviour.UPDATE, Map.of());
        grocy.row(LOCATIONS, 5).put("name", "Weinkeller");
        grocy.add(LOCATIONS, 20, "{\"name\":\"Dachboden\",\"is_freezer\":0,\"active\":1}");

        JsonNode run = imported(ImportBehaviour.SKIP, Map.of());

        assertThat(counts(run, ImportEntity.LOCATION)).isEqualTo("7 1 0 0 6 0");
        assertThat(allLocations()).extracting(LocationView::name).contains("Keller", "Dachboden")
                .doesNotContain("Weinkeller");
    }

    @Test // FM-IMP-1: a record of the same name (ignoring case and accents) is only mapped and never changed
    void sameName_isMappedAndNeverChanged() throws Exception {
        onlyTables(UNITS, LOCATIONS, GROUPS);
        locations.create(new LocationDraft("KELLER", "mine", LocationType.FREEZER, true));
        groups.create(new ProductGroupDraft("Getranke", "mine", true));
        grocy.row(UNITS, unitNumber("Gramm")).put("name", "gramm").put("name_plural", "x").put("active", 0);
        List<UnitView> shipped = allUnits();
        LocationView cellar = location("KELLER");
        List<ProductGroupView> drinks = allGroups();

        JsonNode run = imported(ImportBehaviour.UPDATE, proposals());

        assertThat(counts(run, ImportEntity.LOCATION)).isEqualTo("6 5 0 1 0 0");
        assertThat(codes(run)).containsOnly("RECOGNISED").hasSize(9 + 1 + 1);
        grocy.row(LOCATIONS, 5).put("name", "Weinkeller").put("description", "new"); // not even when it is renamed
        assertThat(counts(imported(ImportBehaviour.SKIP, Map.of()), ImportEntity.LOCATION)).isEqualTo("6 0 0 1 5 0");
        assertThat(counts(imported(ImportBehaviour.UPDATE, Map.of()), ImportEntity.LOCATION))
                .isEqualTo("6 0 0 6 0 0");
        assertThat(allUnits()).containsAll(shipped);
        assertThat(location("KELLER")).isEqualTo(cellar);
        assertThat(allGroups()).hasSize(9).containsAll(drinks);
        assertThat(mappingOf(ImportEntity.LOCATION, 5)).satisfies(mapping -> {
            assertThat(mapping.getInternalId()).isEqualTo(cellar.id());
            assertThat(mapping.isRecordCreated()).isFalse();
        });
        assertThat(mappingOf(ImportEntity.LOCATION, 4).isRecordCreated()).isTrue();

        locations.delete(cellar.id(), location("KELLER").version());
        imported(ImportBehaviour.UPDATE, Map.of()); // created again by the import: its own from now on
        grocy.row(LOCATIONS, 5).put("name", "Gewölbe");
        imported(ImportBehaviour.UPDATE, Map.of());
        assertThat(location("Gewölbe").description()).isEqualTo("new");
    }

    private long unitNumber(String name) {
        for (long id = 2; id <= 15; id++) {
            if (grocy.row(UNITS, id).path("name").asString().equals(name)) {
                return id;
            }
        }
        throw new AssertionError(name);
    }

    private ImportMapping mappingOf(ImportEntity entity, long number) {
        return mappings.findBySourceAndEntity(ImportSource.GROCY, entity).stream()
                .filter(mapping -> mapping.getExternalId().equals(Long.toString(number))).findFirst().orElseThrow();
    }

    @Test // FM-IMP-3: "g" is the gram: a unit is recognised by its name, else by its abbreviation, never by its plural
    void unit_isRecognisedByItsAbbreviation() throws Exception {
        units("g", "Gramm", "Dosis");
        grocy.row(UNITS, 3).put("name_plural", "Gramm");
        long tin = units.create(new UnitDraft("ML", "ML", "Milli", UnitKind.PACKAGE, 0, null, true)).id();
        grocy.add(UNITS, 4, "{\"name\":\"ml\",\"name_plural\":\"ml\"}"); // a name wins over an abbreviation

        JsonNode run = imported(ImportBehaviour.UPDATE, proposals());

        assertThat(counts(run, ImportEntity.UNIT)).isEqualTo("4 1 0 3 0 0");
        long gram = unit("Gramm").id();
        assertThat(mappingOf(ImportEntity.UNIT, 1).getInternalId()).isEqualTo(gram);
        assertThat(mappingOf(ImportEntity.UNIT, 2).getInternalId()).isEqualTo(gram);
        assertThat(mappingOf(ImportEntity.UNIT, 3).getInternalId()).isEqualTo(unit("Dosis").id());
        assertThat(mappingOf(ImportEntity.UNIT, 4).getInternalId()).isEqualTo(tin);
        assertThat(codes(run)).containsExactlyInAnyOrder("MERGED_BY_NAME", "RECOGNISED", "RECOGNISED");
        JsonNode again = imported(ImportBehaviour.UPDATE, Map.of()); // different names, yet the same unit
        assertThat(counts(again, ImportEntity.UNIT)).isEqualTo("4 0 0 4 0 0");
        assertThat(codes(again)).doesNotContain("SEPARATED");
    }

    @Test // FM-IMP-3: Keller and keller become one record, now and in every later import
    void twoRecordsOfOneName_becomeOne() throws Exception {
        onlyTables(LOCATIONS);
        grocy.add(LOCATIONS, 30, "{\"name\":\"keller\",\"description\":\"other\",\"is_freezer\":0,\"active\":1}");

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED"); // a hint is no warning
        assertThat(counts(run, ImportEntity.LOCATION)).isEqualTo("7 6 0 1 0 0");
        assertThat(codes(run)).containsExactly("MERGED_BY_NAME");
        assertThat(location("Keller").description()).isEqualTo("Regal links");
        long cellar = location("Keller").id();
        assertThat(mappings.findAll().stream().filter(mapping -> mapping.getInternalId() == cellar)
                .map(ImportMapping::getExternalId)).containsExactlyInAnyOrder("5", "30");
        assertThat(counts(imported(ImportBehaviour.UPDATE, Map.of()), ImportEntity.LOCATION))
                .isEqualTo("7 0 0 7 0 0");
    }

    @Test // FM-IMP-1: a mapping is never given up because of names; with SKIP nothing at all happens
    void sharedRecord_withSkip_staysShared() throws Exception {
        units("Alpha", "alpha", "Beta");
        conversion(1, 2, 3, "4");
        imported(ImportBehaviour.UPDATE, proposals());
        long shared = unit("Alpha").id();
        grocy.row(UNITS, 1).put("name", "Omega");

        JsonNode run = imported(ImportBehaviour.SKIP, Map.of());

        assertThat(counts(run, ImportEntity.UNIT)).isEqualTo("3 0 0 0 3 0");
        assertThat(counts(run, ImportEntity.UNIT_CONVERSION)).isEqualTo("1 0 0 0 1 0");
        assertThat(codes(run)).containsExactly("MERGED_BY_NAME");
        assertThat(mappingOf(ImportEntity.UNIT, 1).getInternalId()).isEqualTo(shared);
        assertThat(mappingOf(ImportEntity.UNIT, 2).getInternalId()).isEqualTo(shared);
        assertThat(unit("Alpha").id()).isEqualTo(shared);
    }

    @Test // FM-IMP-1: renamed apart, the shared record stays with the one still called like it
    void sharedRecord_withUpdate_staysWithItsName() throws Exception {
        units("Alpha", "alpha", "Beta");
        conversion(1, 2, 3, "4");
        imported(ImportBehaviour.UPDATE, proposals());
        long shared = unit("Alpha").id();
        grocy.row(UNITS, 1).put("name", "Omega");

        JsonNode run = imported(ImportBehaviour.UPDATE, proposals());

        assertThat(counts(run, ImportEntity.UNIT)).isEqualTo("3 1 1 1 0 0"); // "Alpha" is spelled "alpha" now
        assertThat(codes(run)).containsExactly("SEPARATED");
        assertThat(log(run.path("id").asLong(), "en").get(0).path("text").asString()).contains("alpha", "Omega");
        assertThat(mappingOf(ImportEntity.UNIT, 2).getInternalId()).isEqualTo(shared);
        assertThat(unit("alpha").id()).isEqualTo(shared);
        assertThat(mappingOf(ImportEntity.UNIT, 1).getInternalId()).isEqualTo(unit("Omega").id());
        assertThat(mappingOf(ImportEntity.UNIT, 1).isRecordCreated()).isTrue();
        assertThat(allConversions()).anySatisfy(view -> assertThat(view.fromUnit().id()).isEqualTo(shared));
        assertThat(counts(imported(ImportBehaviour.UPDATE, Map.of()), ImportEntity.UNIT)).isEqualTo("3 0 0 3 0 0");
    }

    @Test // FM-IMP-1: when none is called like the shared record any more, the first keeps it and renames it
    void sharedRecord_allRenamed_staysWithTheFirst() throws Exception {
        onlyTables();
        for (int id = 1; id <= 4; id++) {
            grocy.add(LOCATIONS, id, "{\"name\":\"Keller\",\"active\":1}");
        }
        imported(ImportBehaviour.UPDATE, Map.of());
        long shared = location("Keller").id();
        grocy.row(LOCATIONS, 1).put("name", "Nord");
        grocy.row(LOCATIONS, 2).put("name", "Süd");
        grocy.row(LOCATIONS, 3).put("name", "nord");
        grocy.row(LOCATIONS, 4).put("name", "sud");

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(counts(run, ImportEntity.LOCATION)).isEqualTo("4 1 1 2 0 0");
        assertThat(codes(run)).containsExactlyInAnyOrder("MERGED_BY_NAME", "MERGED_BY_NAME", "SEPARATED", "SEPARATED");
        assertThat(location("Nord").id()).isEqualTo(shared);
        assertThat(mappingOf(ImportEntity.LOCATION, 3).getInternalId()).isEqualTo(shared);
        assertThat(mappingOf(ImportEntity.LOCATION, 2).getInternalId()).isEqualTo(location("Süd").id());
        assertThat(mappingOf(ImportEntity.LOCATION, 4).getInternalId()).isEqualTo(location("Süd").id());
    }

    @Test // FM-IMP-1: an own record is not possible under a taken name: the shared one is kept, with all that needs it
    void sharedRecord_renamedToATakenName_isKept() throws Exception {
        units("Alpha", "alpha", "Beta", "Gamma");
        conversion(1, 1, 3, "4");
        imported(ImportBehaviour.UPDATE, proposals());
        long shared = unit("Alpha").id();
        UnitView gamma = unit("Gamma");
        units.update(gamma.id(), gamma.version(), new UnitDraft("Delta", "x", "d", UnitKind.PACKAGE, 1, null, true));
        grocy.row(UNITS, 4).put("name", "Beta"); // wants a taken name itself, so "Delta" stays "Delta"
        grocy.row(UNITS, 1).put("name", "Delta");

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(mappingOf(ImportEntity.UNIT, 1).getInternalId()).isEqualTo(shared);
        assertThat(codes(run)).contains("NAME_TAKEN").doesNotContain("SEPARATED", "CONVERSION_UNIT_MISSING");
        assertThat(counts(run, ImportEntity.UNIT_CONVERSION)).isEqualTo("1 0 0 1 0 0");
    }

    @Test // FM-IMP-1: what Grocy no longer has stays, and the preview counts it
    void recordsGoneInGrocy_areCounted() throws Exception {
        imported(ImportBehaviour.UPDATE, proposals());
        assertThat(codesOf(preview(ImportBehaviour.UPDATE).path("hints"))).doesNotContain("GONE_IN_SOURCE");
        grocy.remove(LOCATIONS, 4);
        grocy.remove(LOCATIONS, 5);
        locations.delete(location("Keller").id(), location("Keller").version()); // gone in both
        grocy.clear(CONVERSIONS);
        grocy.row(STORES, 1).put("name", ""); // left out, but still there

        List<String> gone = new ArrayList<>();
        preview(ImportBehaviour.UPDATE).path("hints").forEach(hint -> {
            if (hint.path("code").asString().equals("GONE_IN_SOURCE")) {
                gone.add(hint.path("entity").asString() + " " + hint.path("arguments").get(0).asString());
            }
        });

        assertThat(gone).containsExactlyInAnyOrder("LOCATION 1", "UNIT_CONVERSION 3");
        assertThat(location("Vorratskammer")).isNotNull();
    }

    @Test // FM-IMP-1: without any record known by its number another address mixes up nothing
    void anotherAddress_withoutAnyMapping_isNoWarning() throws Exception {
        onlyTables();
        assertThat(imported(ImportBehaviour.UPDATE, Map.of()).path("status").asString()).isEqualTo("COMPLETED");
        assertThat(mappings.count()).isZero();
        grocy.movesTo("https://other.example.org/grocy");
        connect("https://other.example.org/grocy", FakeGrocy.KEY);

        assertThat(preview(ImportBehaviour.UPDATE).path("hints")).isEmpty();
        assertThat(codes(imported(ImportBehaviour.UPDATE, Map.of()))).isEmpty();
    }

    @Test // FM-IMP-1: the numbers of another Grocy mean other records
    void anotherAddress_isAWarning() throws Exception {
        onlyTables(LOCATIONS);
        assertThat(preview(ImportBehaviour.UPDATE).path("hints")).isEmpty();
        imported(ImportBehaviour.UPDATE, Map.of());
        String other = "https://other.example.org/grocy";
        grocy.movesTo(other);
        connect("HTTPS://other.example.org/grocy/", FakeGrocy.KEY);

        JsonNode hint = preview(ImportBehaviour.UPDATE).path("hints").get(0);

        assertThat(hint.path("code").asString()).isEqualTo("SOURCE_ADDRESS_CHANGED");
        assertThat(hint.path("level").asString()).isEqualTo("WARNING");
        assertThat(hint.path("text").asString()).contains(FakeGrocy.ADDRESS, other);
        grocy.add(LOCATIONS, 50, "{\"name\":\"Kühlraum\",\"is_freezer\":0}");
        assertThat(imported(ImportBehaviour.UPDATE, Map.of("LOCATION:50:LOCATION_TYPE", "?")).path("status")
                .asString()).isEqualTo("FAILED");
        assertThat(preview(ImportBehaviour.UPDATE).path("hints")).hasSize(1); // a failed run settles nothing
        grocy.remove(LOCATIONS, 50);

        JsonNode unchanged = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(unchanged.path("sourceAddress").asString()).isEqualTo(other);
        assertThat(counts(unchanged, ImportEntity.LOCATION)).isEqualTo("6 0 0 6 0 0"); // refused is nothing
        assertThat(unchanged.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(codes(unchanged)).containsExactly("SOURCE_ADDRESS_CHANGED");
        assertThat(log(unchanged.path("id").asLong(), "en").get(0).path("text").asString())
                .contains(FakeGrocy.ADDRESS, other);
        assertThat(preview(ImportBehaviour.UPDATE).path("hints")).isEmpty(); // although it has mapped nothing anew
        assertThat(codes(imported(ImportBehaviour.UPDATE, Map.of()))).isEmpty();
    }

    @Test // Q-SEC-9: a Grocy that repeats the key brings it into nothing GrocMan stores, logs or answers
    void keyInTextsOfGrocy_goesNowhere() throws Exception {
        onlyTables(LOCATIONS, STORES);
        grocy.row(LOCATIONS, 4).put("name", "Regal " + FakeGrocy.KEY);
        grocy.row(LOCATIONS, 5).put("description", "see " + FakeGrocy.KEY);
        StringBuilder answers = new StringBuilder();

        String logged = logOf(() -> {
            JsonNode preview = preview(ImportBehaviour.UPDATE);
            JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());
            assertThat(counts(run, ImportEntity.LOCATION)).isEqualTo("6 4 0 0 2 0");
            assertThat(codes(run)).containsExactly("KEY_IN_TEXT", "KEY_IN_TEXT");
            grocy.answers("/api/objects/locations", 500, "{\"error_message\":\"" + FakeGrocy.KEY + "\"}");
            JsonNode broken = imported(ImportBehaviour.UPDATE, Map.of());
            assertThat(codes(broken)).containsExactly("SOURCE_NOT_READ");
            answers.append(preview).append(run).append(log(run.path("id").asLong(), "en")).append(broken)
                    .append(log(broken.path("id").asLong(), "de"));
        });

        assertThat(answers.toString()).contains("Regal ***").doesNotContain(FakeGrocy.KEY);
        assertThat(logged).doesNotContain(FakeGrocy.KEY);
        assertThat(allLocations()).extracting(LocationView::name).doesNotContain("Keller").hasSize(4);
        assertThat(messages.findAll()).extracting(message -> message.getRecordName() + message.getArguments())
                .noneMatch(text -> text.contains(FakeGrocy.KEY));
    }

    @Test // FM-IMP-3: whether a location cools is the user's answer, which no later import takes back
    void coolingLocation_staysCooling() throws Exception {
        onlyTables(LOCATIONS);
        imported(ImportBehaviour.UPDATE, Map.of("LOCATION:2:LOCATION_TYPE", "COOLING"));
        grocy.row(LOCATIONS, 2).put("description", "new");

        assertThat(counts(imported(ImportBehaviour.UPDATE, Map.of()), ImportEntity.LOCATION))
                .isEqualTo("6 0 1 5 0 0");

        assertThat(location("Kühlschrank").description()).isEqualTo("new");
        assertThat(location("Kühlschrank").type()).isEqualTo(LocationType.COOLING);
    }

    @Test // FM-IMP-3: Grocy has no order of its groups: new ones come in alphabetical order after those there are
    void newProductGroups_areInAlphabeticalOrder() throws Exception {
        onlyTables();
        groups.create(new ProductGroupDraft("Zuerst", null, true));
        grocy.add(GROUPS, 1, "{\"name\":\"Wurst\"}");
        grocy.add(GROUPS, 2, "{\"name\":\"Äpfel\"}");
        grocy.add(GROUPS, 3, "{\"name\":\"Brot\"}");

        imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(allGroups().stream().sorted(java.util.Comparator.comparingInt(ProductGroupView::sortOrder))
                .map(ProductGroupView::name)).containsExactly("Zuerst", "Äpfel", "Brot", "Wurst");
    }

    @Test // FM-IMP-1: a record deleted in GrocMan is created again, and the mapping follows
    void deletedRecord_isCreatedAgain() throws Exception {
        imported(ImportBehaviour.UPDATE, proposals());
        LocationView cellar = location("Keller");
        locations.delete(cellar.id(), cellar.version());
        ConversionView pound = allConversions().stream().filter(view -> view.fromUnit().name().equals("Pfund"))
                .findFirst().orElseThrow();
        conversions.delete(pound.id(), pound.version());
        long mapped = mappings.count();

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(counts(run, ImportEntity.LOCATION)).isEqualTo("6 1 0 5 0 0");
        assertThat(counts(run, ImportEntity.UNIT_CONVERSION)).isEqualTo("3 1 0 2 0 0");
        assertThat(location("Keller").id()).isNotEqualTo(cellar.id());
        assertThat(mappingOf(ImportEntity.LOCATION, 5).getInternalId()).isEqualTo(location("Keller").id());
        assertThat(mappings.count()).isEqualTo(mapped);
        assertThat(counts(imported(ImportBehaviour.UPDATE, Map.of()), ImportEntity.LOCATION))
                .isEqualTo("6 0 0 6 0 0");
    }

    @Test // FM-IMP-1: a mapping that moves to a record made by hand does not make it the import's
    void deletedRecordMadeAgainByHand_isForeign() throws Exception {
        onlyTables(LOCATIONS);
        imported(ImportBehaviour.UPDATE, Map.of());
        assertThat(mappingOf(ImportEntity.LOCATION, 5).isRecordCreated()).isTrue();
        locations.delete(location("Keller").id(), location("Keller").version());
        locations.create(new LocationDraft("Keller", "by hand", LocationType.COOLING, true));
        LocationView byHand = location("Keller");

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(codes(run)).containsExactly("RECOGNISED");
        assertThat(mappingOf(ImportEntity.LOCATION, 5).getInternalId()).isEqualTo(byHand.id());
        assertThat(mappingOf(ImportEntity.LOCATION, 5).isRecordCreated()).isFalse();
        grocy.row(LOCATIONS, 5).put("name", "Weinkeller").put("description", "from Grocy");
        assertThat(counts(imported(ImportBehaviour.UPDATE, Map.of()), ImportEntity.LOCATION))
                .isEqualTo("6 0 0 6 0 0");
        assertThat(location("Keller")).isEqualTo(byHand);
    }

    @Test // FM-IMP-1: names passed on from one record to another in Grocy; a swap cannot be followed
    void renamedRecords_passTheirNamesOn() throws Exception {
        onlyTables(LOCATIONS);
        imported(ImportBehaviour.UPDATE, Map.of());
        long cellar = location("Keller").id();
        grocy.row(LOCATIONS, 4).put("name", "Keller");
        grocy.row(LOCATIONS, 5).put("name", "Weinkeller");
        grocy.add(LOCATIONS, 40, "{\"name\":\"Vorratskammer\",\"is_freezer\":0,\"active\":1}");

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(counts(run, ImportEntity.LOCATION)).isEqualTo("7 1 2 4 0 0");
        assertThat(location("Weinkeller").id()).isEqualTo(cellar);
        grocy.row(LOCATIONS, 4).put("name", "Weinkeller");
        grocy.row(LOCATIONS, 5).put("name", "Keller");
        JsonNode swapped = imported(ImportBehaviour.UPDATE, Map.of());
        assertThat(swapped.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(counts(swapped, ImportEntity.LOCATION)).isEqualTo("7 0 0 5 2 0");
        assertThat(codes(swapped)).containsExactly("NAME_TAKEN", "NAME_TAKEN");
    }

    @Test // FM-IMP-1: with SKIP a record keeps its name, so the new one of that name is this record too
    void newRecordWithTheNameOfARenamedOne_withSkip_sharesIt() throws Exception {
        onlyTables(LOCATIONS);
        imported(ImportBehaviour.UPDATE, Map.of());
        grocy.row(LOCATIONS, 5).put("name", "Weinkeller");
        grocy.add(LOCATIONS, 41, "{\"name\":\"Keller\",\"is_freezer\":0,\"active\":1}");
        grocy.add(LOCATIONS, 42, "{\"name\":\"keller\",\"is_freezer\":0,\"active\":1}");

        JsonNode run = imported(ImportBehaviour.SKIP, Map.of());

        assertThat(counts(run, ImportEntity.LOCATION)).isEqualTo("8 0 0 2 6 0");
        assertThat(codes(run)).containsExactly("SHARED_WITH_RENAMED", "SHARED_WITH_RENAMED");
        assertThat(log(run.path("id").asLong(), "en").get(0).path("text").asString())
                .contains("\"Keller\"", "No. 5", "\"Weinkeller\"");
        long cellar = location("Keller").id();
        for (long number : new long[] {5, 41, 42}) {
            assertThat(mappingOf(ImportEntity.LOCATION, number).getInternalId()).isEqualTo(cellar);
        }
        assertThat(counts(imported(ImportBehaviour.SKIP, Map.of()), ImportEntity.LOCATION)).isEqualTo("8 0 0 0 8 0");
    }

    @ParameterizedTest // FM-IMP-1: a record of GrocMan is never renamed, so both rows of Grocy mean it
    @EnumSource(ImportBehaviour.class)
    void newUnitWithTheNameOfARenamedOne_sharesTheUnitOfGrocMan(ImportBehaviour behaviour) throws Exception {
        units("Liter", "Beta");
        imported(ImportBehaviour.UPDATE, proposals());
        UnitView litre = unit("Liter");
        grocy.row(UNITS, 1).put("name", "Wasserglas");
        grocy.add(UNITS, 9, "{\"name\":\"Liter\",\"name_plural\":\"Liter\",\"active\":1}");
        conversion(1, 9, 2, "4");

        JsonNode run = imported(behaviour, Map.of());

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(codes(run)).containsExactlyInAnyOrder("RECOGNISED", "SHARED_WITH_RENAMED");
        assertThat(counts(run, ImportEntity.UNIT)).isEqualTo(behaviour == ImportBehaviour.UPDATE
                ? "3 0 0 3 0 0" : "3 0 0 2 1 0"); // "Beta" is the import's and skipped
        assertThat(mappingOf(ImportEntity.UNIT, 1).getInternalId()).isEqualTo(litre.id());
        assertThat(mappingOf(ImportEntity.UNIT, 9).getInternalId()).isEqualTo(litre.id());
        assertThat(mappingOf(ImportEntity.UNIT, 9).isRecordCreated()).isFalse();
        assertThat(unit("Liter").version()).isEqualTo(litre.version());
        assertThat(factors("Liter", "Beta")).singleElement()
                .satisfies(factor -> assertThat(factor).isEqualByComparingTo("4"));
        long mapped = mappings.count();

        JsonNode again = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(counts(again, ImportEntity.UNIT)).isEqualTo("3 0 0 3 0 0");
        assertThat(counts(again, ImportEntity.UNIT_CONVERSION)).isEqualTo("1 0 0 1 0 0");
        assertThat(codes(again)).doesNotContain("SEPARATED", "SHARED_WITH_RENAMED", "NAME_TAKEN");
        assertThat(mappings.count()).isEqualTo(mapped);
        assertThat(mappingOf(ImportEntity.UNIT, 1).getInternalId()).isEqualTo(litre.id());
        assertThat(mappingOf(ImportEntity.UNIT, 9).getInternalId()).isEqualTo(litre.id());
    }

    @Test // FM-IMP-1: the same for a unit recognised by its abbreviation
    void newUnitWithTheAbbreviationOfARenamedOne_sharesTheUnit() throws Exception {
        units("g");
        imported(ImportBehaviour.UPDATE, proposals());
        long gram = unit("Gramm").id();
        assertThat(mappingOf(ImportEntity.UNIT, 1).getInternalId()).isEqualTo(gram);
        grocy.row(UNITS, 1).put("name", "Pfiff");
        grocy.add(UNITS, 9, "{\"name\":\"G\",\"active\":1}");

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(codes(run)).containsExactlyInAnyOrder("RECOGNISED", "SHARED_WITH_RENAMED");
        assertThat(mappingOf(ImportEntity.UNIT, 9).getInternalId()).isEqualTo(gram);
        assertThat(counts(imported(ImportBehaviour.UPDATE, Map.of()), ImportEntity.UNIT)).isEqualTo("2 0 0 2 0 0");
        assertThat(mappingOf(ImportEntity.UNIT, 1).getInternalId()).isEqualTo(gram);
    }

    @Test // FM-IMP-1: a record of the import that cannot get its new name keeps the old one, and both rows mean it
    void newRecordWithTheNameOfOneThatCannotBeRenamed_sharesIt() throws Exception {
        onlyTables(LOCATIONS);
        imported(ImportBehaviour.UPDATE, Map.of());
        long cellar = location("Keller").id();
        locations.create(new LocationDraft("Weinkeller", null, LocationType.NORMAL, true));
        long wine = location("Weinkeller").id();
        grocy.row(LOCATIONS, 5).put("name", "Weinkeller");
        grocy.add(LOCATIONS, 41, "{\"name\":\"Keller\",\"description\":\"Regal links\",\"active\":1}");

        for (int round = 1; round <= 2; round++) {
            JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

            assertThat(counts(run, ImportEntity.LOCATION)).isEqualTo("7 0 0 6 1 0");
            assertThat(codes(run)).contains("NAME_TAKEN").doesNotContain("SEPARATED");
            assertThat(codes(run).contains("SHARED_WITH_RENAMED")).isEqualTo(round == 1);
            assertThat(mappingOf(ImportEntity.LOCATION, 5).getInternalId()).isEqualTo(cellar);
            assertThat(mappingOf(ImportEntity.LOCATION, 41).getInternalId()).isEqualTo(cellar);
        }
        assertThat(location("Weinkeller").id()).isEqualTo(wine);
        locations.delete(wine, location("Weinkeller").version());

        assertThat(codes(imported(ImportBehaviour.UPDATE, Map.of()))).containsExactly("SEPARATED"); // the name is free

        assertThat(mappingOf(ImportEntity.LOCATION, 5).getInternalId()).isEqualTo(location("Weinkeller").id());
        assertThat(mappingOf(ImportEntity.LOCATION, 41).getInternalId()).isEqualTo(cellar);
    }

    @Test // FM-IMP-1, FM-IMP-5: every row read is counted and mapped in the run that reads it
    void newRowWithTheNewNameOfARecognisedRecord_isCountedAndMapped() throws Exception {
        onlyTables();
        locations.create(new LocationDraft("Fach", null, LocationType.NORMAL, true));
        grocy.add(LOCATIONS, 1, "{\"name\":\"Fach\",\"active\":1}");
        grocy.add(LOCATIONS, 2, "{\"name\":\"Keller\",\"active\":1}");
        imported(ImportBehaviour.UPDATE, Map.of());
        grocy.row(LOCATIONS, 1).put("name", "Keller");
        grocy.row(LOCATIONS, 2).put("name", "Weinkeller");
        grocy.add(LOCATIONS, 3, "{\"name\":\"keller\",\"active\":1}");

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(counts(run, ImportEntity.LOCATION)).isEqualTo("3 0 1 2 0 0");
        assertThat(mappingOf(ImportEntity.LOCATION, 3).getInternalId()).isEqualTo(location("Fach").id());
        assertThat(mappingOf(ImportEntity.LOCATION, 3).isRecordCreated()).isFalse();
    }

    @Test // FM-IMP-1: the row called like a record of the import decides its values in the run that maps it
    void newRowCalledLikeASharedRecord_leadsAtOnce() throws Exception {
        onlyTables();
        grocy.add(LOCATIONS, 1, "{\"name\":\"Keller\",\"description\":\"alt\",\"active\":1}");
        imported(ImportBehaviour.UPDATE, Map.of());
        locations.create(new LocationDraft("Weinkeller", null, LocationType.NORMAL, true));
        grocy.row(LOCATIONS, 1).put("name", "Weinkeller"); // taken, so the record stays "Keller"
        grocy.add(LOCATIONS, 2, "{\"name\":\"Keller\",\"description\":\"neu\",\"active\":0}");
        grocy.add(LOCATIONS, 3, "{\"name\":\"keller\",\"description\":\"x\",\"active\":1}");

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(counts(run, ImportEntity.LOCATION)).isEqualTo("3 0 1 1 1 0");
        LocationView cellar = location("Keller");
        assertThat(cellar.description()).isEqualTo("neu");
        assertThat(cellar.active()).isFalse();
        for (long number = 1; number <= 3; number++) {
            assertThat(mappingOf(ImportEntity.LOCATION, number).getInternalId()).isEqualTo(cellar.id());
        }
        assertThat(counts(imported(ImportBehaviour.UPDATE, Map.of()), ImportEntity.LOCATION))
                .isEqualTo("3 0 0 2 1 0");
        assertThat(location("Keller").version()).isEqualTo(cellar.version());
    }

    @Test // FM-IMP-3: what GrocMan cannot store never fails the stage and is never cut silently
    void valuesGrocManCannotStore_areNamed() throws Exception {
        onlyTables();
        grocy.add(UNITS, 1, "{\"name\":\"" + "x".repeat(101) + "\"}");
        grocy.add(UNITS, 2, "{\"name\":\"a\\u200Bb\"}");
        grocy.add(UNITS, 3, "{\"name\":null}");
        grocy.add(UNITS, 4, "{\"name\":\" Rolle \",\"name_plural\":\"" + "y".repeat(101)
                + "\",\"description\":\" " + "d".repeat(600) + "\"}");
        grocy.add(UNITS, 5, "{\"name\":\"Tube\",\"name_plural\":\"Tuben\",\"description\":\"a\\u0000b\"}");
        grocy.add(CONVERSIONS, 1, "{\"from_qu_id\":1,\"to_qu_id\":4,\"factor\":2,\"product_id\":null}");
        grocy.add(CONVERSIONS, 2, "{\"from_qu_id\":4,\"to_qu_id\":99,\"factor\":2,\"product_id\":null}");

        JsonNode run = imported(ImportBehaviour.UPDATE, proposals());

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(run.path("warnings").asInt()).isEqualTo(8);
        assertThat(counts(run, ImportEntity.UNIT)).isEqualTo("5 2 0 0 3 0");
        assertThat(counts(run, ImportEntity.UNIT_CONVERSION)).isEqualTo("2 0 0 0 2 0");
        assertThat(codes(run)).containsExactlyInAnyOrder("NAME_TOO_LONG", "NAME_NOT_USABLE", "NAME_NOT_USABLE",
                "PLURAL_NOT_USABLE", "DESCRIPTION_SHORTENED", "DESCRIPTION_CHARACTERS_REMOVED",
                "CONVERSION_UNIT_MISSING", "CONVERSION_UNIT_MISSING");
        assertThat(unit("Rolle").description()).isEqualTo("d".repeat(500));
        assertThat(unit("Rolle").namePlural()).isEqualTo("Rolle");
        assertThat(unit("Tube").description()).isEqualTo("ab");
    }

    // --- Conversions (FM-IMP-3) -------------------------------------------------------------------------------------

    private void units(String... names) {
        onlyTables();
        for (int index = 0; index < names.length; index++) {
            grocy.add(UNITS, index + 1L, "{\"name\":\"" + names[index] + "\",\"name_plural\":\"" + names[index]
                    + "\",\"active\":1}");
        }
    }

    private void conversion(long id, long from, long to, String factor) {
        grocy.add(CONVERSIONS, id, "{\"from_qu_id\":" + from + ",\"to_qu_id\":" + to + ",\"factor\":" + factor
                + ",\"product_id\":null}");
    }

    @Test // FM-IMP-3: the direction that fits, the rounding, what is left out
    void conversions_onePerPair() throws Exception {
        units("Alpha", "Beta", "Gamma", "Delta");
        conversion(1, 1, 2, "1.3333333333333333");
        conversion(2, 2, 1, "0.75");
        conversion(3, 1, 3, "3.3333333333333335");
        conversion(4, 3, 1, "0.30000000000000004");
        conversion(5, 1, 4, "0.0000001");
        conversion(6, 2, 3, "2");
        conversion(7, 3, 2, "0.5");
        conversion(8, 2, 4, "null");

        JsonNode run = imported(ImportBehaviour.UPDATE, proposals());

        assertThat(factors("Beta", "Alpha")).singleElement()
                .satisfies(factor -> assertThat(factor).isEqualByComparingTo("0.75"));
        assertThat(factors("Alpha", "Gamma")).singleElement()
                .satisfies(factor -> assertThat(factor).isEqualByComparingTo("3.333333"));
        assertThat(factors("Beta", "Gamma")).hasSize(1);
        assertThat(factors("Alpha", "Delta")).isEmpty();
        assertThat(counts(run, ImportEntity.UNIT_CONVERSION)).isEqualTo("5 3 0 0 2 0");
        assertThat(codes(run)).containsExactlyInAnyOrder("CONVERSION_ROUNDED", "CONVERSION_FACTOR_NOT_USABLE",
                "CONVERSION_FACTOR_NOT_USABLE"); // directions that differ by rounding only are no contradiction

        JsonNode again = imported(ImportBehaviour.UPDATE, Map.of());
        assertThat(counts(again, ImportEntity.UNIT_CONVERSION)).isEqualTo("5 0 0 3 2 0");
        grocy.row(CONVERSIONS, 2).put("factor", 0.8); // an imported conversion follows Grocy
        grocy.row(CONVERSIONS, 1).put("factor", 1.25);
        assertThat(counts(imported(ImportBehaviour.UPDATE, Map.of()), ImportEntity.UNIT_CONVERSION))
                .isEqualTo("5 0 1 2 2 0");
        assertThat(allConversions()).hasSize(shippedConversions.size() + 3).anySatisfy(
                view -> assertThat(view.factor()).isEqualByComparingTo("1.25"));
    }

    @Test // FM-IMP-3: a conversion GrocMan had before keeps its factor
    void conversionOfGrocMan_isKept() throws Exception {
        grocy.row(CONVERSIONS, 1).put("factor", 1001);
        grocy.remove(CONVERSIONS, 2);
        grocy.remove(CONVERSIONS, 3); // litre: only the direction GrocMan does not keep is left

        JsonNode run = imported(ImportBehaviour.UPDATE, proposals());

        assertThat(counts(run, ImportEntity.UNIT_CONVERSION)).isEqualTo("3 1 0 1 1 0");
        assertThat(codes(run)).filteredOn(code -> code.startsWith("CONVERSION")).containsExactly("CONVERSION_KEPT");
        JsonNode kept = read(mvc.perform(get(RUNS + "/" + run.path("id").asLong()
                + "/messages?entity=UNIT_CONVERSION&level=WARNING").with(TestUsers.as(admin))
                .header(HttpHeaders.ACCEPT_LANGUAGE, "de"))).path("content");
        assertThat(kept).hasSize(1);
        assertThat(kept.get(0).path("text").asString()).contains("1000", "1001");
        assertThat(allConversions()).noneMatch(view -> view.factor().compareTo(new BigDecimal(1001)) == 0);
    }

    @Test // FM-IMP-3: a factor of 1 is a question and never proposed as "take"
    void factorOne_isAsked() throws Exception {
        units("Alpha", "Beta", "Gamma");
        conversion(1, 1, 2, "1");
        conversion(2, 2, 1, "1");
        conversion(3, 1, 3, "1");
        JsonNode preview = preview(ImportBehaviour.UPDATE);
        JsonNode question = question(preview, "UNIT_CONVERSION:1:CONVERSION_OF_ONE");
        assertThat(question.path("proposal").asString()).isEqualTo("LEAVE_OUT");
        assertThat(question.path("text").asString()).contains("Alpha", "Beta");
        assertThat(counts(preview, ImportEntity.UNIT_CONVERSION)).isEqualTo("2 0 0 0 2 0");
        Map<String, String> answers = proposals();
        answers.put("UNIT_CONVERSION:1:CONVERSION_OF_ONE", "TAKE");

        JsonNode run = imported(ImportBehaviour.UPDATE, answers);

        assertThat(factors("Alpha", "Beta")).hasSize(1);
        assertThat(factors("Alpha", "Gamma")).isEmpty();
        assertThat(codes(run)).containsExactly("CONVERSION_NOT_CONFIRMED");
        JsonNode left = log(run.path("id").asLong(), "en").get(0);
        assertThat(left.path("questionKey").asString()).isEqualTo("UNIT_CONVERSION:3:CONVERSION_OF_ONE");
    }

    @Test // W26.3: an answer is remembered: the next import needs none, and another one replaces it
    void answers_areRemembered() throws Exception {
        units("Alpha", "Beta");
        conversion(1, 1, 2, "1");
        String key = "UNIT_CONVERSION:1:CONVERSION_OF_ONE";
        assertThat(question(preview(ImportBehaviour.UPDATE), key).path("answeredBefore").asBoolean()).isFalse();
        JsonNode unanswered = imported(ImportBehaviour.UPDATE, Map.of());
        assertThat(codes(unanswered)).hasSize(7).containsOnly("ANSWER_MISSING"); // one message for each question
        assertThat(answerRows.count()).isZero();
        imported(ImportBehaviour.UPDATE, proposals());

        JsonNode question = question(preview(ImportBehaviour.UPDATE), key);
        assertThat(question.path("answeredBefore").asBoolean()).isTrue();
        assertThat(question.path("required").asBoolean()).isFalse();
        assertThat(question.path("proposal").asString()).isEqualTo("LEAVE_OUT");
        JsonNode again = imported(ImportBehaviour.UPDATE, Map.of());
        assertThat(again.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(codes(again)).containsExactly("CONVERSION_NOT_CONFIRMED");
        assertThat(factors("Alpha", "Beta")).isEmpty();

        imported(ImportBehaviour.UPDATE, Map.of(key, "TAKE"));
        assertThat(factors("Alpha", "Beta")).hasSize(1);
        assertThat(answerRows.findAll()).filteredOn(row -> row.getQuestionKey().equals(key))
                .extracting(row -> row.given().answer()).containsExactly("TAKE");
        assertThat(answerRows.count()).isEqualTo(7);

        allConversions().stream().filter(view -> view.fromUnit().name().equals("Alpha"))
                .forEach(view -> conversions.delete(view.id(), view.version()));
        units.delete(unit("Beta").id(), unit("Beta").version());
        JsonNode recreated = imported(ImportBehaviour.UPDATE, Map.of()); // a unit asked for before needs none either
        assertThat(recreated.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(unit("Beta").abbreviation()).isEqualTo("Beta");
        assertThat(factors("Alpha", "Beta")).hasSize(1);
    }

    @Test // FM-IMP-3: what was confirmed is that two units are equal, not what the row with this number says
    void confirmation_isOfTheTwoUnits() throws Exception {
        units("Alpha", "Beta", "Gamma", "Delta");
        conversion(1, 1, 2, "1");
        String key = "UNIT_CONVERSION:1:CONVERSION_OF_ONE";
        Map<String, String> answers = proposals();
        answers.put(key, "TAKE");
        imported(ImportBehaviour.UPDATE, answers);
        grocy.row(CONVERSIONS, 1).put("from_qu_id", 3).put("to_qu_id", 4);

        JsonNode asked = question(preview(ImportBehaviour.UPDATE), key);
        assertThat(asked.path("answeredBefore").asBoolean()).isFalse();
        assertThat(asked.path("required").asBoolean()).isTrue();
        assertThat(asked.path("proposal").asString()).isEqualTo("LEAVE_OUT");
        JsonNode refused = imported(ImportBehaviour.UPDATE, Map.of());
        assertThat(refused.path("status").asString()).isEqualTo("FAILED");
        assertThat(codes(refused)).containsExactly("ANSWER_MISSING");
        assertThat(factors("Gamma", "Delta")).isEmpty();

        assertThat(imported(ImportBehaviour.UPDATE, Map.of(key, "TAKE")).path("status").asString())
                .isEqualTo("COMPLETED");
        assertThat(factors("Gamma", "Delta")).hasSize(1);
    }

    @Test // FM-IMP-3: unchanged is the pair of units, whatever else Grocy changes about row and units
    void confirmation_countsWhileTheUnitsAreTheSame() throws Exception {
        units("Alpha", "Beta");
        conversion(1, 1, 2, "1");
        String key = "UNIT_CONVERSION:1:CONVERSION_OF_ONE";
        Map<String, String> answers = proposals();
        answers.put(key, "TAKE");
        imported(ImportBehaviour.UPDATE, answers);
        allConversions().stream().filter(view -> view.fromUnit().name().equals("Alpha"))
                .forEach(view -> conversions.delete(view.id(), view.version()));
        grocy.row(UNITS, 1).put("name", "ALPHA").put("description", "new");
        grocy.row(CONVERSIONS, 1).put("from_qu_id", 2).put("to_qu_id", 1);

        assertThat(question(preview(ImportBehaviour.UPDATE), key).path("answeredBefore").asBoolean()).isTrue();
        assertThat(imported(ImportBehaviour.UPDATE, Map.of()).path("status").asString()).isEqualTo("COMPLETED");

        assertThat(factors("Beta", "ALPHA").size() + factors("ALPHA", "Beta").size()).isEqualTo(1);
    }

    @Test // FM-IMP-3: another Grocy has another location of this number
    void answerAboutALocation_isNotOfAnotherOne() throws Exception {
        onlyTables();
        String key = "LOCATION:4:LOCATION_TYPE";
        grocy.add(LOCATIONS, 4, "{\"name\":\"Vorrat\",\"is_freezer\":0,\"active\":1}");
        imported(ImportBehaviour.UPDATE, Map.of(key, "COOLING"));
        assertThat(location("Vorrat").type()).isEqualTo(LocationType.COOLING);
        locations.delete(location("Vorrat").id(), location("Vorrat").version());
        grocy.row(LOCATIONS, 4).put("description", "new");
        assertThat(question(preview(ImportBehaviour.UPDATE), key).path("proposal").asString()).isEqualTo("COOLING");
        String other = "https://other.example.org";
        grocy.movesTo(other);
        connect(other, FakeGrocy.KEY);
        grocy.row(LOCATIONS, 4).put("name", "Garage");

        JsonNode asked = question(preview(ImportBehaviour.UPDATE), key);
        imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(asked.path("answeredBefore").asBoolean()).isFalse();
        assertThat(asked.path("proposal").asString()).isEqualTo("NORMAL");
        assertThat(location("Garage").type()).isEqualTo(LocationType.NORMAL);
    }

    @Test // FM-IMP-3: "created by an import" belongs to the conversion, not to the row of Grocy it came from
    void conversionEnteredAgainInGrocy_followsGrocy() throws Exception {
        units("Alpha", "Beta");
        conversion(1, 1, 2, "4");
        imported(ImportBehaviour.UPDATE, proposals());
        grocy.remove(CONVERSIONS, 1);
        conversion(2, 1, 2, "5");

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(counts(run, ImportEntity.UNIT_CONVERSION)).isEqualTo("1 0 1 0 0 0");
        assertThat(factors("Alpha", "Beta").getFirst()).isEqualByComparingTo("5");
        grocy.remove(CONVERSIONS, 2);
        conversion(3, 1, 2, "5"); // the same factor under a new number inherits it
        imported(ImportBehaviour.UPDATE, Map.of());
        assertThat(mappingOf(ImportEntity.UNIT_CONVERSION, 3).isRecordCreated()).isTrue();
        grocy.row(CONVERSIONS, 3).put("factor", 6);
        imported(ImportBehaviour.UPDATE, Map.of());
        assertThat(factors("Alpha", "Beta").getFirst()).isEqualByComparingTo("6");
    }

    @Test // FM-IMP-3: a conversion that was only recognised never becomes the import's
    void recognisedConversion_isNotTheImports() throws Exception {
        units("Alpha", "Beta");
        imported(ImportBehaviour.UPDATE, proposals());
        conversions.createGlobal(new ConversionDraft(unit("Alpha").id(), unit("Beta").id(), new BigDecimal(4), "mine"));
        conversion(1, 1, 2, "4");
        assertThat(counts(imported(ImportBehaviour.UPDATE, Map.of()), ImportEntity.UNIT_CONVERSION))
                .isEqualTo("1 0 0 1 0 0");
        assertThat(mappingOf(ImportEntity.UNIT_CONVERSION, 1).isRecordCreated()).isFalse();
        grocy.row(CONVERSIONS, 1).put("factor", 5);

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(codes(run)).containsExactly("CONVERSION_KEPT");
        assertThat(factors("Alpha", "Beta").getFirst()).isEqualByComparingTo("4");
    }

    @Test // FM-IMP-3: a factor of 1 needs the confirmation also as a change
    void factorChangedToOne_isAsked() throws Exception {
        units("Alpha", "Beta");
        conversion(1, 1, 2, "4");
        imported(ImportBehaviour.UPDATE, proposals());
        grocy.row(CONVERSIONS, 1).put("factor", 1);

        assertThat(codes(imported(ImportBehaviour.UPDATE, Map.of()))).containsExactly("ANSWER_MISSING");
        imported(ImportBehaviour.UPDATE, proposals());
        assertThat(factors("Alpha", "Beta").getFirst()).isEqualByComparingTo("4");
        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of("UNIT_CONVERSION:1:CONVERSION_OF_ONE", "TAKE"));

        assertThat(counts(run, ImportEntity.UNIT_CONVERSION)).isEqualTo("1 0 1 0 0 0");
        assertThat(factors("Alpha", "Beta").getFirst()).isEqualByComparingTo("1");
        assertThat(preview(ImportBehaviour.UPDATE).path("questions")).isEmpty(); // it is so already
    }

    @Test // FM-IMP-3: directions that do not fit each other
    void contradictoryDirections_areNamed() throws Exception {
        units("Alpha", "Beta");
        conversion(1, 1, 2, "2");
        conversion(2, 2, 1, "3");

        JsonNode run = imported(ImportBehaviour.UPDATE, proposals());

        assertThat(codes(run)).containsExactly("CONVERSION_OPPOSITE_CONTRADICTORY");
        assertThat(log(run.path("id").asLong(), "en").get(0).path("arguments")).extracting(JsonNode::asString)
                .containsExactly("3", "2");
        assertThat(factors("Alpha", "Beta").getFirst()).isEqualByComparingTo("2");
        assertThat(factors("Beta", "Alpha")).isEmpty();
    }

    @Test // FM-IMP-3: of the two directions the one GrocMan can store exactly
    void exactDirection_isPreferred() throws Exception {
        units("Alpha", "Beta");
        conversion(1, 1, 2, "0.3333333333333333");
        conversion(2, 2, 1, "3");

        JsonNode run = imported(ImportBehaviour.UPDATE, proposals());

        assertThat(factors("Beta", "Alpha").getFirst()).isEqualByComparingTo("3");
        assertThat(codes(run)).isEmpty();
    }

    @Test // FM-IMP-3: units that are one in GrocMan
    void conversionsOfMergedUnits() throws Exception {
        units("Alpha", "alpha", "Beta");
        conversion(1, 1, 2, "5");
        conversion(2, 1, 3, "2");
        conversion(3, 2, 3, "4");

        JsonNode run = imported(ImportBehaviour.UPDATE, proposals());

        assertThat(counts(run, ImportEntity.UNIT_CONVERSION)).isEqualTo("2 1 0 0 1 0");
        assertThat(codes(run)).containsExactlyInAnyOrder("MERGED_BY_NAME", "CONVERSION_SAME_UNIT",
                "CONVERSION_CONTRADICTORY");
        assertThat(factors("Alpha", "Beta")).singleElement()
                .satisfies(factor -> assertThat(factor).isEqualByComparingTo("2"));
    }

    @Test // FM-IMP-1, FM-IMP-3: of two units that are one in GrocMan, the one called like it says what it holds
    void conversionOfTheUnitCalledLikeTheRecord_counts() throws Exception {
        units("Liter", "Beta");
        imported(ImportBehaviour.UPDATE, proposals());
        grocy.row(UNITS, 1).put("name", "Wasserglas");
        grocy.add(UNITS, 9, "{\"name\":\"Liter\",\"name_plural\":\"Liter\",\"active\":1}");
        conversion(1, 1, 2, "1");
        conversion(2, 2, 1, "1");
        JsonNode asked = question(preview(ImportBehaviour.UPDATE), "UNIT_CONVERSION:1:CONVERSION_OF_ONE");
        assertThat(asked.path("text").asString()).contains("1 Wasserglas", "Liter");
        conversion(3, 9, 2, "4");
        conversion(4, 2, 9, "0.25");

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of("UNIT_CONVERSION:1:CONVERSION_OF_ONE", "TAKE"));

        assertThat(factors("Liter", "Beta")).singleElement()
                .satisfies(factor -> assertThat(factor).isEqualByComparingTo("4"));
        List<JsonNode> left = new ArrayList<>();
        log(run.path("id").asLong(), "en").forEach(message -> {
            if (message.path("code").asString().equals("CONVERSION_OF_RENAMED_UNIT")) {
                left.add(message);
            }
        });
        assertThat(left).extracting(message -> message.path("recordName").asString())
                .containsExactly("Wasserglas \u2192 Beta", "Beta \u2192 Wasserglas");
        assertThat(left.getFirst().path("text").asString()).contains("factor 1 ", "4 from \"Liter \u2192 Beta\"");
        assertThat(counts(imported(ImportBehaviour.UPDATE, Map.of()), ImportEntity.UNIT_CONVERSION))
                .isEqualTo("1 0 0 1 0 0");
    }

    // --- Runs (FM-IMP-2, FM-IMP-5, W26.4) ---------------------------------------------------------------------------

    @Test // W26.3: a missing or unusable answer refuses the stage; nothing is guessed, nothing saved
    void unusableAnswers_refuseTheStage() throws Exception {
        JsonNode missing = imported(ImportBehaviour.UPDATE, Map.of());
        requireNothingSaved(missing);
        List<String> notAnswered = new ArrayList<>();
        errorsOf(missing).forEach(message -> notAnswered.add(message.path("questionKey").asString()));
        assertThat(notAnswered).hasSize(16).doesNotHaveDuplicates() // the locations need no answer
                .contains("UNIT:11:UNIT_ABBREVIATION", "UNIT:14:UNIT_PLURAL");
        assertThat(codesOf(errorsOf(missing))).containsOnly("ANSWER_MISSING");

        Map<String, String> answers = proposals();
        answers.put("UNIT:11:UNIT_ABBREVIATION", "KG");
        answers.put("UNIT:12:UNIT_ABBREVIATION", "12");
        answers.put("UNIT:13:UNIT_DECIMALS", "7");
        answers.put("UNIT:14:UNIT_PLURAL", "a\u200Bb");
        answers.put("LOCATION:2:LOCATION_TYPE", "FREEZER");
        JsonNode unusable = imported(ImportBehaviour.UPDATE, answers);
        requireNothingSaved(unusable);
        assertThat(errorsOf(unusable)).extracting(message -> message.path("questionKey").asString()).containsExactly(
                "UNIT:11:UNIT_ABBREVIATION", "UNIT:12:UNIT_ABBREVIATION", "UNIT:13:UNIT_DECIMALS",
                "UNIT:14:UNIT_PLURAL", "LOCATION:2:LOCATION_TYPE");
        assertThat(codesOf(errorsOf(unusable))).containsExactly("ANSWER_ABBREVIATION_TAKEN", "ANSWER_NOT_USABLE",
                "ANSWER_NOT_USABLE", "ANSWER_NOT_USABLE", "ANSWER_NOT_USABLE");
    }

    private JsonNode errorsOf(JsonNode run) throws Exception {
        return read(mvc.perform(get(RUNS + "/" + run.path("id").asLong() + "/messages?level=ERROR&size=100")
                .with(TestUsers.as(admin))).andExpect(status().isOk())).path("content");
    }

    private void requireNothingSaved(JsonNode run) {
        assertThat(run.path("status").asString()).isEqualTo("FAILED");
        assertThat(run.path("errors").asInt()).isPositive();
        assertThat(run.path("stages").get(0).path("status").asString()).isEqualTo("FAILED");
        assertThat(counts(run, ImportEntity.UNIT)).isEqualTo("14 0 0 0 0 14");
        assertThat(allLocations()).isEmpty();
        assertThat(allUnits()).hasSize(shippedUnits.size());
        assertThat(mappings.count()).isZero();
        assertThat(answerRows.count()).isZero();
    }

    @Test // FM-IMP-2: a stage that fails near its end is rolled back as a whole
    void failingStage_isRolledBack() throws Exception {
        Map<String, String> answers = proposals();
        doThrow(new IllegalStateException("broken by the test")).when(groupAdapter).create(any());
        JsonNode broken = imported(ImportBehaviour.UPDATE, answers);
        requireNothingSaved(broken);
        assertThat(codesOf(errorsOf(broken))).containsExactly("UNEXPECTED_FAILURE");

        doThrow(new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION)).when(groupAdapter).create(any());
        JsonNode overtaken = imported(ImportBehaviour.UPDATE, answers);
        requireNothingSaved(overtaken);
        assertThat(codesOf(errorsOf(overtaken))).containsExactly("CHANGED_MEANWHILE");
    }

    @Test // FM-IMP-2: Grocy fails in the middle of a stage
    void grocyFailingMeanwhile_failsTheRun() throws Exception {
        grocy.fails("/api/objects/product_groups", LookupFailure.TIMEOUT);

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(run.path("status").asString()).isEqualTo("FAILED");
        assertThat(log(run.path("id").asLong(), "de").get(0).path("text").asString()).isEqualTo(
                "Grocy konnte nicht gelesen werden. Keine vollständige Antwort innerhalb der Zeit.");
        send(post(PREVIEW), body(ImportBehaviour.UPDATE)).andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value(ErrorCodes.GROCY_NOT_READABLE));
    }

    @Test // FM-IMP-2: a Grocy in use is a warning
    void grocyChangedWhileRead_isAWarning() throws Exception {
        onlyTables(STORES);
        grocy.beforeAnswer(path -> {
            if (path.endsWith(STORES)) {
                grocy.answers(FakeGrocy.CHANGED, 200, "{\"changed_time\":\"2026-12-30 09:00:00\"}");
            }
        });

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(run.path("status").asString()).isEqualTo("COMPLETED_WITH_WARNINGS");
        assertThat(codes(run)).containsExactly("GROCY_CHANGED_WHILE_READING");
        assertThat(allStores()).hasSize(5);
    }

    @Test // W26.4: one run at a time, and its progress is visible while its transaction is open
    void secondRun_isRefusedWhileOneRuns() throws Exception {
        Map<String, String> answers = proposals();
        CountDownLatch arrived = new CountDownLatch(1);
        CountDownLatch released = new CountDownLatch(1);
        doAnswer(call -> {
            arrived.countDown();
            released.await(60, TimeUnit.SECONDS);
            return call.callRealMethod();
        }).when(groupAdapter).create(any());
        JsonNode begun = begun(ImportBehaviour.UPDATE, answers);
        assertThat(begun.path("status").asString()).isEqualTo("RUNNING");
        long id = begun.path("id").asLong();
        try {
            assertThat(arrived.await(60, TimeUnit.SECONDS)).isTrue();

            JsonNode running = run(id);
            assertThat(running.path("status").asString()).isEqualTo("RUNNING");
            assertThat(running.path("stages").get(0).path("status").asString()).isEqualTo("RUNNING");
            assertThat(counts(running, ImportEntity.LOCATION)).isEqualTo("6 6 0 0 0 0");
            assertThat(counts(running, ImportEntity.PRODUCT_GROUP)).isEqualTo("9 0 0 0 0 0");
            assertThat(running.has("finishedAt")).isFalse();
            send(post(RUN), body(ImportBehaviour.UPDATE)).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCodes.IMPORT_RUNNING));
        } finally {
            released.countDown();
        }
        assertThat(finished(id).path("status").asString()).isEqualTo("COMPLETED");
    }

    @Test // FM-IMP-2: of runs started at the same moment one begins
    void runsStartedAtOnce_oneBegins() throws Exception {
        CountDownLatch released = new CountDownLatch(1);
        onlyTables(GROUPS);
        doAnswer(call -> {
            released.await(60, TimeUnit.SECONDS);
            return call.callRealMethod();
        }).when(groupAdapter).create(any());
        try {
            List<Integer> statuses = ParallelRequests.run(3, () -> send(post(RUN), body(ImportBehaviour.UPDATE))
                    .andReturn().getResponse().getStatus());

            assertThat(statuses).containsExactlyInAnyOrder(202, 409, 409);
        } finally {
            released.countDown();
        }
        await().atMost(60, TimeUnit.SECONDS).until(() -> runs.findByStatus(ImportRunStatus.RUNNING).isEmpty());
    }

    @Test // FM-IMP-2: the database lets one run begin, also for two instances, neither of which sees the other's
    void runsBegunAtOnce_oneIsRefusedByTheDatabase() throws Exception {
        ImportRequest request = new ImportRequest(java.util.Set.of(ImportScope.MASTER_DATA), ImportBehaviour.SKIP,
                Map.of());

        HeldTransactions.defaultIsolation(transactions).race(
                () -> runLog.begin(request, stages, GrocyVersion.OLDEST, FakeGrocy.ADDRESS),
                () -> assertThatThrownBy(() -> runLog.begin(request, stages, GrocyVersion.OLDEST, FakeGrocy.ADDRESS))
                        .isInstanceOfSatisfying(ConflictException.class,
                                refused -> assertThat(refused.getCode()).isEqualTo(ErrorCodes.IMPORT_RUNNING)));

        assertThat(runs.findByStatus(ImportRunStatus.RUNNING)).hasSize(1);
        runLog.interruptLeftOvers();
    }

    @Test // FM-IMP-2, FM-IMP-5: the application is stopped during a run
    void closingDuringARun_savesNothingOfTheStage() throws Exception {
        onlyTables(LOCATIONS, GROUPS);
        CountDownLatch arrived = new CountDownLatch(1);
        doAnswer(call -> {
            arrived.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException stopped) {
                // the application stops: the stage is not told in any other way
            }
            return call.callRealMethod();
        }).doCallRealMethod().when(groupAdapter).create(any()); // only the first waits, so a run that went on would end
        ImportRunner closed = new ImportRunner(access, allStages, reader, runLog, origins, rememberedAnswers,
                entityManager, transactions);
        long id = closed.start(new ImportRequest(java.util.Set.of(ImportScope.MASTER_DATA), ImportBehaviour.UPDATE,
                Map.of("LOCATION:2:LOCATION_TYPE", "COOLING")));
        assertThat(arrived.await(60, TimeUnit.SECONDS)).isTrue();

        closed.close();

        assertThat(allLocations()).isEmpty();
        assertThat(allGroups()).isEmpty();
        assertThat(mappings.count()).isZero();
        assertThat(answerRows.count()).isZero();
        assertThat(run(id).path("status").asString()).isEqualTo("RUNNING");
        startUp.get("interruptedImportsAtStart").afterSingletonsInstantiated();
        JsonNode run = run(id);
        assertThat(run.path("status").asString()).isEqualTo("INTERRUPTED");
        assertThat(run.path("stages").get(0).path("status").asString()).isEqualTo("INTERRUPTED");
        assertThat(codes(run)).containsExactly("RUN_INTERRUPTED");
    }

    @Test // FM-IMP-5: a run the stop of the application cut off is marked at the next start
    void interruptedRun_isMarkedAtStart() throws Exception {
        ImportRequest request = new ImportRequest(java.util.Set.of(ImportScope.MASTER_DATA), ImportBehaviour.SKIP,
                Map.of());
        long id = runLog.begin(request, stages, GrocyVersion.OLDEST, FakeGrocy.ADDRESS);
        long begun = id;
        runLog.stageBegins(begun, ImportStageKey.BASIC_MASTER_DATA);

        startUp.get("interruptedImportsAtStart").afterSingletonsInstantiated();

        JsonNode run = run(id);
        assertThat(run.path("status").asString()).isEqualTo("INTERRUPTED");
        assertThat(run.path("stages").get(0).path("status").asString()).isEqualTo("INTERRUPTED");
        assertThat(run.has("finishedAt")).isTrue();
        assertThat(run.has("startedBy")).isFalse();
        assertThat(codes(run)).containsExactly("RUN_INTERRUPTED");
        assertThat(run.path("warnings").asInt()).isEqualTo(1);
        long pending = runLog.begin(request, stages, GrocyVersion.OLDEST, FakeGrocy.ADDRESS); // left over, no restart
        onlyTables();
        assertThat(imported(ImportBehaviour.UPDATE, Map.of()).path("status").asString()).isEqualTo("COMPLETED");
        assertThat(run(pending).path("stages").get(0).path("status").asString()).isEqualTo("NOT_RUN");
    }

    @Test // FM-IMP-5: stopped right after its last stage was saved, a run is complete
    void runCutOffAfterItsLastStage_isCompleted() throws Exception {
        long id = beganAndCompleted(stages);

        startUp.get("interruptedImportsAtStart").afterSingletonsInstantiated();

        JsonNode run = run(id);
        assertThat(run.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(run.has("finishedAt")).isTrue();
        assertThat(codes(run)).isEmpty();
    }

    @Test // FM-IMP-5: between two stages nothing was under way that could have been lost
    void runCutOffBetweenStages_doesNotSaySomethingWasLost() throws Exception {
        long id = beganAndCompleted(List.of());

        startUp.get("interruptedImportsAtStart").afterSingletonsInstantiated();

        assertThat(run(id).path("status").asString()).isEqualTo("INTERRUPTED");
        assertThat(codes(run(id))).containsExactly("RUN_INTERRUPTED_BETWEEN_STAGES");
        assertThat(log(id, "en").get(0).path("text").asString()).doesNotContain("Nothing");
    }

    @Test // FM-IMP-5: a run whose stage had failed has failed
    void runCutOffAfterAFailedStage_hasFailed() throws Exception {
        long id = beganAndCompleted(List.of());
        ImportStage failed = stages.getFirst();
        runLog.stageEnds(id, failed.key(), new StageReport(failed.entities()), ImportStageStatus.FAILED);

        startUp.get("interruptedImportsAtStart").afterSingletonsInstantiated();

        assertThat(run(id).path("status").asString()).isEqualTo("FAILED");
    }

    private long beganAndCompleted(List<ImportStage> completed) {
        long id = runLog.begin(new ImportRequest(java.util.Set.of(ImportScope.MASTER_DATA), ImportBehaviour.SKIP,
                Map.of()), stages, GrocyVersion.OLDEST, FakeGrocy.ADDRESS);
        for (ImportStage stage : completed) {
            runLog.stageBegins(id, stage.key());
            runLog.stageEnds(id, stage.key(), new StageReport(stage.entities()), ImportStageStatus.COMPLETED);
        }
        return id;
    }

    @Test // FM-IMP-5, Q-I18N-1: the log in the language of its reader, with paging and level
    void log_isReadInBothLanguages() throws Exception {
        onlyTables();
        grocy.hasVersion("4.9.0");
        grocy.add(UNITS, 7, "{\"name\":\"" + "x".repeat(300) + "\"}");
        long id = imported(ImportBehaviour.UPDATE, Map.of()).path("id").asLong();

        assertThat(codesOf(log(id, "en"))).containsExactly("GROCY_VERSION_NEWER", "NAME_TOO_LONG");
        JsonNode english = log(id, "en").get(1);
        assertThat(english.path("text").asString()).isEqualTo("Left out: the name has more than 100 characters.");
        assertThat(english.path("entity").asString()).isEqualTo("UNIT");
        assertThat(english.path("externalId").asString()).isEqualTo("7");
        assertThat(english.path("recordName").asString()).hasSize(250);
        assertThat(english.path("arguments").get(0).asString()).isEqualTo("100");
        assertThat(log(id, "de").get(1).path("text").asString())
                .isEqualTo("Ausgelassen: Der Name hat mehr als 100 Zeichen.");
        mvc.perform(get(RUNS + "/" + id + "/messages?level=WARNING&size=1").with(TestUsers.as(admin)))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].code").value("NAME_TOO_LONG"));
        for (String filter : List.of("entity=UNIT", "entity=UNIT&level=WARNING")) {
            mvc.perform(get(RUNS + "/" + id + "/messages?" + filter).with(TestUsers.as(admin)))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].entity").value("UNIT"));
        }
        for (String filter : List.of("entity=STORE", "entity=UNIT&level=ERROR")) {
            mvc.perform(get(RUNS + "/" + id + "/messages?" + filter).with(TestUsers.as(admin)))
                    .andExpect(jsonPath("$.totalElements").value(0));
        }
        for (String path : List.of("/999999999", "/999999999/messages")) {
            mvc.perform(get(RUNS + path).with(TestUsers.as(admin))).andExpect(status().isNotFound());
        }
    }

    @Test // W26.4, API-C-4: the runs, newest first
    void runs_areListedNewestFirst() throws Exception {
        onlyTables();
        long first = imported(ImportBehaviour.UPDATE, Map.of()).path("id").asLong();
        long second = imported(ImportBehaviour.SKIP, Map.of()).path("id").asLong();

        mvc.perform(get(RUNS).with(TestUsers.as(admin))).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(second))
                .andExpect(jsonPath("$.content[0].behaviour").value("SKIP"))
                .andExpect(jsonPath("$.content[0].scope[0]").value("MASTER_DATA"))
                .andExpect(jsonPath("$.content[0].startedBy.id").value(admin.id()))
                .andExpect(jsonPath("$.content[1].id").value(first));
        mvc.perform(get(RUNS + "?sort=startedAt,asc").with(TestUsers.as(admin)))
                .andExpect(jsonPath("$.content[0].id").value(first));
    }

    @Test // Q-SEC-10: the records name the user who started the run
    void importedRecords_nameTheUser() throws Exception {
        onlyTables(LOCATIONS);
        imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(mappings.findAll()).isNotEmpty().extracting(BaseEntity::getCreatedBy).containsOnly(admin.id());
    }

    @Test // API-C-5: a request that says nothing usable
    void malformedRequests_areRefused() throws Exception {
        send(post(PREVIEW), Map.of("scope", List.of(), "behaviour", "UPDATE")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("scope"));
        send(post(RUN), Map.of("scope", List.of("MASTER_DATA"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("behaviour"));
        Map<String, Object> twice = body(ImportBehaviour.UPDATE);
        twice.put("answers", List.of(Map.of("key", "a", "answer", "1"), Map.of("key", "a", "answer", "2")));
        send(post(RUN), twice).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("answers[1].key"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_DUPLICATE));
    }

    @Test // Q-SEC-5: only administrators of the settings
    void endpoints_needSettingsAdmin() throws Exception {
        Permission[] others = java.util.Arrays.stream(Permission.values())
                .filter(permission -> permission != Permission.SETTINGS_ADMIN).toArray(Permission[]::new);
        String body = json.writeValueAsString(body(ImportBehaviour.UPDATE));
        List<Function<String, MockHttpServletRequestBuilder>> methods = List.of(
                path -> post(path).contentType(MediaType.APPLICATION_JSON).content(body),
                path -> get(path));
        Map<String, Integer> endpoints = Map.of(CONNECTION, 0, PREVIEW, 0, RUN, 0, RUNS, 1, RUNS + "/1", 1,
                RUNS + "/1/messages", 1);
        for (Map.Entry<String, Integer> endpoint : endpoints.entrySet()) {
            mvc.perform(methods.get(endpoint.getValue()).apply(endpoint.getKey())
                    .with(TestUsers.withPermissions(others))).andExpect(status().isForbidden());
        }
        assertThat(grocy.requests()).isEmpty();
        assertThat(runs.count()).isZero();
    }

    // --- Statements (Q-NF-1) ----------------------------------------------------------------------------------------

    /** Of a whole run, without the requests that ask for its progress. */
    private long statementsOfRun(ImportBehaviour behaviour, Map<String, String> answers) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            runner.start(new ImportRequest(java.util.Set.of(ImportScope.MASTER_DATA), behaviour, answers));
            await().atMost(120, TimeUnit.SECONDS).until(runner::isIdle);
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private void many(String table, int from, int to) {
        for (int id = from; id <= to; id++) {
            grocy.add(table, id, "{\"name\":\"Record " + id + "\",\"name_plural\":\"Records " + id
                    + "\",\"description\":\"d\",\"active\":1,\"is_freezer\":0}");
        }
    }

    /** The services ask for each record whether its name is free, for its place in the order and for its uses. */
    private long statementsOfTheService(Runnable create) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        create.run(); // the ids come in blocks: the second creation draws none
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            create.run();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private void requireNoStatementsPerRecord(String table, Runnable create) throws Exception {
        onlyTables();
        long perRecord = statementsOfTheService(create);
        many(table, 1001, 1000 + FEW);
        long few = statementsOfRun(ImportBehaviour.UPDATE, Map.of());
        long fewAgain = statementsOfRun(ImportBehaviour.UPDATE, Map.of());
        grocy.clear(table);
        many(table, 2001, 2000 + MANY);

        long many = statementsOfRun(ImportBehaviour.UPDATE, Map.of());

        // writes go in batches and ids come in blocks of 50
        assertThat(many - few).isLessThanOrEqualTo(perRecord * (MANY - FEW) + BATCHES_AND_BLOCKS);
        assertThat(statementsOfRun(ImportBehaviour.UPDATE, Map.of())).as("nothing changed")
                .isBetween(fewAgain - BLOCKS_PER_RUN, fewAgain + BLOCKS_PER_RUN);
    }

    @Test // Q-NF-1, FM-IMP-1: the import adds no statement of its own to those the services need for a record
    void import_needsNoStatementOfItsOwnPerRecord() throws Exception {
        requireNoStatementsPerRecord(LOCATIONS, () -> locations.create(
                new LocationDraft("L" + System.nanoTime(), null, LocationType.NORMAL, true)));
        requireNoStatementsPerRecord(GROUPS, () -> groups.create(
                new ProductGroupDraft("G" + System.nanoTime(), null, true)));
    }
}
