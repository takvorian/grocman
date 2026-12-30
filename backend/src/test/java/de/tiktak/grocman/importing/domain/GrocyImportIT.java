package de.tiktak.grocman.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.barcode.domain.LookupFailure;
import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.domain.UnitKind;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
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
import de.tiktak.grocman.setting.persistence.SettingRepository;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import de.tiktak.grocman.testsupport.TestUsers;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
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
@ExtendWith(OutputCaptureExtension.class)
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
    private ImportRunRepository runs;
    @Autowired
    private ImportRunMessageRepository messages;
    @Autowired
    private ImportRunLog runLog;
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
        Map<String, String> answers = new LinkedHashMap<>();
        for (JsonNode question : preview(ImportBehaviour.UPDATE).path("questions")) {
            answers.put(question.path("key").asString(), question.path("proposal").asString("?"));
        }
        return answers;
    }

    private static List<Map<String, String>> asList(Map<String, String> answers) {
        return answers.entrySet().stream().map(answer -> Map.of("key", answer.getKey(), "answer", answer.getValue()))
                .toList();
    }

    private long start(ImportBehaviour behaviour, Map<String, String> answers) throws Exception {
        Map<String, Object> body = body(behaviour);
        body.put("answers", asList(answers));
        return read(send(post(RUN), body).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("RUNNING"))).path("id").asLong();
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

    @Test // W26.2, Q-SEC-9: every failed check is a result, and the key is nowhere
    void connection_failures(CapturedOutput output) throws Exception {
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

        assertThat(output.getAll()).doesNotContain(FakeGrocy.KEY).doesNotContain("WrongKey4711");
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
        "https://", "http://a b"})
    void address_mustBeComplete(String address) throws Exception {
        connect(null, null);

        send(put("/api/v1/settings"), Map.of("settings", List.of(entry("import.grocyAddress", address))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_WEB_ADDRESS_INVALID));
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
        assertThat(counts(preview, ImportEntity.UNIT)).startsWith("14 5 ").endsWith(" 0 0");
        assertThat(counts(preview, ImportEntity.UNIT_CONVERSION)).isEqualTo("3 1 0 2 0 0");
        assertThat(counts(preview, ImportEntity.LOCATION)).isEqualTo("6 6 0 0 0 0");
        assertThat(counts(preview, ImportEntity.STORE)).isEqualTo("5 5 0 0 0 0");
        assertThat(counts(preview, ImportEntity.PRODUCT_GROUP)).isEqualTo("9 9 0 0 0 0");
        assertThat(preview.path("hints")).isEmpty();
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

        JsonNode kind = question(preview, "UNIT:15:UNIT_KIND"); // Pfund -> Gramm, a weight GrocMan ships
        assertThat(kind.path("proposal").asString()).isEqualTo("WEIGHT");
        assertThat(kind.path("form").asString()).isEqualTo("CHOICE");
        assertThat(kind.path("required").asBoolean()).isTrue();
        assertThat(kind.path("choices")).hasSize(UnitKind.values().length);
        assertThat(question(preview, "UNIT:15:UNIT_DECIMALS").path("proposal").asString()).isEqualTo("3");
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
        grocy.add(UNITS, 3, "{\"name\":\"kg\",\"name_plural\":\"x\"}");
        grocy.add(UNITS, 4, "{\"name\":\"Rolle\",\"name_plural\":\"x\"}");
        JsonNode preview = preview(ImportBehaviour.UPDATE);

        for (int id = 1; id <= 3; id++) {
            assertThat(question(preview, "UNIT:" + id + ":UNIT_ABBREVIATION").has("proposal")).isFalse();
        }
        assertThat(question(preview, "UNIT:4:UNIT_ABBREVIATION").path("proposal").asString()).isEqualTo("Rolle");
    }

    // --- Import (FM-IMP-1, FM-IMP-3) --------------------------------------------------------------------------------

    @Test // FM-IMP-1, FM-IMP-3, FM-IMP-5: the recorded household twice, without duplicates
    void household_importedTwice_changesNothingTheSecondTime() throws Exception {
        Map<String, String> answers = proposals();
        answers.put("LOCATION:2:LOCATION_TYPE", "COOLING");
        answers.put("UNIT:14:UNIT_PLURAL", "Netze");
        answers.put("UNIT:13:UNIT_KIND", "COUNT");

        JsonNode first = imported(ImportBehaviour.UPDATE, answers);

        assertThat(first.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(first.path("stages").get(0).path("status").asString()).isEqualTo("COMPLETED");
        assertThat(first.path("startedBy").path("id").asLong()).isEqualTo(admin.id());
        assertThat(first.path("sourceVersion").asString()).isEqualTo("4.8.0");
        assertThat(first.has("finishedAt")).isTrue();
        assertThat(counts(first, ImportEntity.UNIT)).startsWith("14 5 ");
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
        assertThat(counts(third, ImportEntity.UNIT)).isEqualTo("14 0 0 0 14 0");
        assertThat(counts(third, ImportEntity.UNIT_CONVERSION)).isEqualTo("3 0 0 0 3 0");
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
            assertThat(unit.description()).isEqualTo("1.000 g");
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
        locations.update(fridge.id(), fridge.version(), new LocationDraft("Fridge", "mine", LocationType.COOLING, true));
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

    @Test // FM-IMP-3: a record of the same name (ignoring case and accents) is the same record
    void sameName_isMappedToTheExistingRecord() throws Exception {
        onlyTables(LOCATIONS, GROUPS);
        long cellar = locations.create(new LocationDraft("KELLER", null, LocationType.COOLING, true)).id();
        groups.create(new ProductGroupDraft("Getranke", "mine", true));

        JsonNode run = imported(ImportBehaviour.UPDATE, Map.of());

        assertThat(counts(run, ImportEntity.LOCATION)).isEqualTo("6 5 1 0 0 0");
        assertThat(location("Keller").id()).isEqualTo(cellar);
        assertThat(location("Keller").type()).isEqualTo(LocationType.COOLING);
        assertThat(allGroups()).hasSize(9).extracting(ProductGroupView::name).contains("Getränke");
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

        grocy.row(LOCATIONS, 30).put("name", "Weinkeller"); // renamed apart: a record of its own
        assertThat(counts(imported(ImportBehaviour.UPDATE, Map.of()), ImportEntity.LOCATION))
                .isEqualTo("7 1 0 6 0 0");
        assertThat(location("Weinkeller").id()).isNotEqualTo(cellar);
        assertThat(counts(imported(ImportBehaviour.UPDATE, Map.of()), ImportEntity.LOCATION))
                .isEqualTo("7 0 0 7 0 0");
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
        assertThat(mappings.count()).isEqualTo(mapped);
        assertThat(counts(imported(ImportBehaviour.UPDATE, Map.of()), ImportEntity.LOCATION))
                .isEqualTo("6 0 0 6 0 0");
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

    @Test // FM-IMP-1: with SKIP the name of a record that stays as it is remains taken
    void newRecordWithATakenName_isLeftOut() throws Exception {
        onlyTables(LOCATIONS);
        imported(ImportBehaviour.UPDATE, Map.of());
        grocy.row(LOCATIONS, 5).put("name", "Weinkeller");
        grocy.add(LOCATIONS, 41, "{\"name\":\"Keller\",\"is_freezer\":0,\"active\":1}");
        grocy.add(LOCATIONS, 42, "{\"name\":\"keller\",\"is_freezer\":0,\"active\":1}");

        JsonNode run = imported(ImportBehaviour.SKIP, Map.of());

        assertThat(counts(run, ImportEntity.LOCATION)).isEqualTo("8 0 0 0 8 0");
        assertThat(codes(run)).containsExactlyInAnyOrder("NAME_TAKEN", "MERGED_BY_NAME");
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
                "CONVERSION_FACTOR_NOT_USABLE");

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
        assertThat(codes(run)).containsExactly("CONVERSION_KEPT");
        assertThat(log(run.path("id").asLong(), "de").get(0).path("text").asString()).contains("1000", "1001");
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
        assertThat(preview(ImportBehaviour.UPDATE).path("questions")).hasSize(1); // the one left out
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

    // --- Runs (FM-IMP-2, FM-IMP-5, W26.4) ---------------------------------------------------------------------------

    @Test // W26.3: a missing or unusable answer refuses the stage; nothing is guessed, nothing saved
    void unusableAnswers_refuseTheStage() throws Exception {
        JsonNode missing = imported(ImportBehaviour.UPDATE, Map.of());
        requireNothingSaved(missing);
        assertThat(codes(missing)).hasSize(16).containsOnly("ANSWER_MISSING"); // the locations need no answer

        Map<String, String> answers = proposals();
        answers.put("UNIT:11:UNIT_ABBREVIATION", "KG");
        answers.put("UNIT:12:UNIT_ABBREVIATION", "12");
        answers.put("UNIT:13:UNIT_DECIMALS", "7");
        answers.put("UNIT:14:UNIT_PLURAL", "a\u200Bb");
        answers.put("LOCATION:2:LOCATION_TYPE", "FREEZER");
        JsonNode unusable = imported(ImportBehaviour.UPDATE, answers);
        requireNothingSaved(unusable);
        assertThat(codes(unusable)).containsExactly("ANSWER_ABBREVIATION_TAKEN", "ANSWER_NOT_USABLE",
                "ANSWER_NOT_USABLE", "ANSWER_NOT_USABLE", "ANSWER_NOT_USABLE");
    }

    private void requireNothingSaved(JsonNode run) {
        assertThat(run.path("status").asString()).isEqualTo("FAILED");
        assertThat(run.path("errors").asInt()).isPositive();
        assertThat(run.path("stages").get(0).path("status").asString()).isEqualTo("FAILED");
        assertThat(counts(run, ImportEntity.UNIT)).isEqualTo("14 0 0 0 0 14");
        assertThat(allLocations()).isEmpty();
        assertThat(allUnits()).hasSize(shippedUnits.size());
        assertThat(mappings.count()).isZero();
    }

    @Test // FM-IMP-2: a stage that fails near its end is rolled back as a whole
    void failingStage_isRolledBack() throws Exception {
        Map<String, String> answers = proposals();
        doThrow(new IllegalStateException("broken by the test")).when(groupAdapter).create(any());
        JsonNode broken = imported(ImportBehaviour.UPDATE, answers);
        requireNothingSaved(broken);
        assertThat(codes(broken)).containsExactly("UNEXPECTED_FAILURE");

        doThrow(new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION)).when(groupAdapter).create(any());
        JsonNode overtaken = imported(ImportBehaviour.UPDATE, answers);
        requireNothingSaved(overtaken);
        assertThat(codes(overtaken)).containsExactly("CHANGED_MEANWHILE");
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
        long id = start(ImportBehaviour.UPDATE, answers);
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

    @Test // FM-IMP-5: a run the stop of the application cut off is marked at the next start
    void interruptedRun_isMarkedAtStart() throws Exception {
        ImportRequest request = new ImportRequest(java.util.Set.of(ImportScope.MASTER_DATA), ImportBehaviour.SKIP,
                Map.of());
        long id = runLog.begin(request, stages, GrocyVersion.OLDEST);
        long begun = id;
        runLog.stageBegins(begun, ImportStageKey.BASIC_MASTER_DATA);

        startUp.get("interruptedImportsAtStart").afterSingletonsInstantiated();

        JsonNode run = run(id);
        assertThat(run.path("status").asString()).isEqualTo("INTERRUPTED");
        assertThat(run.path("stages").get(0).path("status").asString()).isEqualTo("INTERRUPTED");
        assertThat(run.has("finishedAt")).isTrue();
        assertThat(run.has("startedBy")).isFalse();
        long pending = runLog.begin(request, stages, GrocyVersion.OLDEST); // left over without a restart
        onlyTables();
        assertThat(imported(ImportBehaviour.UPDATE, Map.of()).path("status").asString()).isEqualTo("COMPLETED");
        assertThat(run(pending).path("stages").get(0).path("status").asString()).isEqualTo("NOT_RUN");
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
}
