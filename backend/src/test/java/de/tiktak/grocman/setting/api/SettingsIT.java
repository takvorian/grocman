package de.tiktak.grocman.setting.api;

import static de.tiktak.grocman.testsupport.JsonAssertions.absent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.setting.domain.GeneralSettings;
import de.tiktak.grocman.setting.domain.Setting;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestSettings;
import de.tiktak.grocman.testsupport.TestToken;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Global settings through the API (FM-SET, W23.1, W23.4, API-BASE {@code GET/PUT /settings}, Q-NF-5, Q-NF-2,
 * Q-NF-3, API-C-6). Every test starts and ends with all global settings at their defaults (other tests rely on them).
 */
@IntegrationTest
@Import(TestSettings.class)
class SettingsIT {

    private static final String SETTINGS = "/api/v1/settings";
    private static final RequestPostProcessor ADMIN = TestUsers.withPermissions(Permission.SETTINGS_ADMIN);
    private static final RequestPostProcessor PLAIN_USER = TestUsers.withPermissions(Permission.STOCK_READ);
    private static final RequestPostProcessor MASTERDATA_USER =
            TestUsers.withPermissions(Permission.MASTERDATA_WRITE);
    private static final int PARALLEL_ROUNDS = 5;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SettingRepository repository;

    @Autowired
    private SettingsService settings;

    @Autowired
    private JsonMapper json;

    @Autowired
    private TestUsers users;

    @BeforeEach
    @AfterEach
    void resetGlobalSettings() {
        repository.deleteAll(repository.findAll().stream().filter(row -> row.getOwnerId() == 0L).toList());
        settings.loadAtStart();
    }

    @Test // FM-SET, Q-NF-5, W23.1: without rows every user sees the defaults of the settings readable by all
    void plainUser_seesTheReadableSettingsWithTheirDefaults() throws Exception {
        mvc.perform(get(SETTINGS).with(PLAIN_USER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].key").value(contains("general.colorScheme", "general.currency",
                        "general.timeZone", "general.weekStart", "labels.defaultFormatId",
                        "shopping.priceHistoryPeriod", "stock.bestBeforeLeadDays", "stock.chillLeadDays",
                        "stock.defaultLocationId", "stock.defaultUnitId", "stock.useByLeadDays")))
                .andExpect(jsonPath("$[2].type").value("TIME_ZONE"))
                .andExpect(absent("$[2]", "value"))
                .andExpect(jsonPath("$[2].defaultValue").value("Europe/Berlin"))
                .andExpect(jsonPath("$[2].stored").value(false))
                .andExpect(absent("$[2]", "version"))
                // M1-B0 (9): time zones and currencies to choose from, sorted, like the other choice types
                .andExpect(jsonPath("$[2].allowedValues").value(hasItems("Europe/Berlin", "UTC", "America/New_York")))
                .andExpect(jsonPath("$[2].allowedValues").value(not(hasItem("Etc/GMT+1"))))
                .andExpect(jsonPath("$[1].allowedValues").value(hasItems("EUR", "CHF", "USD")))
                .andExpect(jsonPath("$[1].allowedValues").value(not(hasItem("XXX"))))
                .andExpect(jsonPath("$[*].changeable").value(everyItem(is(false)))) // M1-B0 (9)
                .andExpect(jsonPath("$[1].defaultValue").value("EUR"))
                .andExpect(jsonPath("$[3].type").value("ENUM"))
                .andExpect(jsonPath("$[3].enumName").value("DayOfWeek"))
                .andExpect(jsonPath("$[3].defaultValue").value("SATURDAY")) // O11, FM-MP-1
                .andExpect(jsonPath("$[3].allowedValues.length()").value(7))
                .andExpect(jsonPath("$[0].enumName").value("ColorScheme"))
                .andExpect(jsonPath("$[0].defaultValue").value("SYSTEM"))
                .andExpect(jsonPath("$[0].secret").value(false));

        assertThat(settings.timeZone()).isEqualTo(ZoneId.of("Europe/Berlin"));
        assertThat(settings.currency()).isEqualTo(Currency.getInstance("EUR"));
        assertThat(settings.weekStart()).isEqualTo(java.time.DayOfWeek.SATURDAY);
    }

    @Test // W23.1, W23.4: SETTINGS_ADMIN sees every global setting, a secret only as "stored"
    void settingsAdministrator_seesAllGlobalSettings() throws Exception {
        mvc.perform(get(SETTINGS).with(ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].key").value(hasItem("test.apiKey")))
                .andExpect(jsonPath("$[*].key").value(hasItem("test.integer")))
                .andExpect(jsonPath("$[*].key").value(not(hasItem("user.colorScheme"))))
                .andExpect(jsonPath("$[?(@.key == 'test.apiKey')].secret").value(contains(true)))
                .andExpect(jsonPath("$[?(@.key == 'test.apiKey')].type").value(contains("SECRET")));
    }

    @Test // M1-B0 (9), W23.1: each entry says whether the signed-in user may change it
    void entries_sayWhetherTheUserMayChangeThem() throws Exception {
        mvc.perform(get(SETTINGS).with(ADMIN))
                .andExpect(jsonPath("$[?(@.key == 'general.currency')].changeable").value(contains(true)))
                .andExpect(jsonPath("$[?(@.key == 'test.masterdataLimit')].changeable").value(contains(false)));
        mvc.perform(get(SETTINGS).with(MASTERDATA_USER))
                .andExpect(jsonPath("$[?(@.key == 'general.currency')].changeable").value(contains(false)))
                .andExpect(jsonPath("$[?(@.key == 'test.masterdataLimit')].changeable").value(contains(true)));
    }

    @Test // a setting with another permission is visible to the users holding it
    void permissionOfASetting_makesItVisible() throws Exception {
        mvc.perform(get(SETTINGS).with(MASTERDATA_USER))
                .andExpect(jsonPath("$[*].key").value(hasItem("test.masterdataLimit")))
                .andExpect(jsonPath("$[*].key").value(not(hasItem("test.integer"))));
    }

    @Test // Q-SEC-1
    void anonymous_isUnauthenticated() throws Exception {
        mvc.perform(get(SETTINGS)).andExpect(status().isUnauthorized());
        mvc.perform(put(SETTINGS).with(users.anonymous()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"settings\":[]}"))
                .andExpect(status().isUnauthorized());
    }

    @Test // FM-SET, Q-NF-5, W23.1: change, read back, used by the domain and by GET /system/info; reset to default
    void timeZoneAndCurrency_changeAndReset() throws Exception {
        putSettings(ADMIN, entry("general.timeZone", "\"America/New_York\"", null),
                entry("general.currency", "\"CHF\"", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.key == 'general.timeZone')].value").value(contains("America/New_York")))
                .andExpect(jsonPath("$[?(@.key == 'general.timeZone')].stored").value(contains(true)))
                .andExpect(jsonPath("$[?(@.key == 'general.timeZone')].version").value(contains(0)));

        mvc.perform(get(SETTINGS).with(PLAIN_USER))
                .andExpect(jsonPath("$[?(@.key == 'general.currency')].value").value(contains("CHF")));
        assertThat(settings.timeZone()).isEqualTo(ZoneId.of("America/New_York"));
        assertThat(settings.currency()).isEqualTo(Currency.getInstance("CHF"));
        mvc.perform(get("/api/v1/system/info").with(PLAIN_USER))
                .andExpect(jsonPath("$.defaultTimeZone").value("America/New_York"));

        putSettings(ADMIN, entry("general.timeZone", "null", 0L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.key == 'general.timeZone')].stored").value(contains(false)))
                .andExpect(jsonPath("$[?(@.key == 'general.timeZone')].value").doesNotExist())
                .andExpect(jsonPath("$[?(@.key == 'general.timeZone')].version").value(contains(1)));
        assertThat(settings.timeZone()).isEqualTo(ZoneId.of("Europe/Berlin"));
        // Q-NF-2: the reset keeps the row without value, so that the version keeps counting
        assertThat(repository.findByOwnerIdAndSettingKey(0L, "general.timeZone")).get()
                .extracting(Setting::getSettingValue).isNull();
        mvc.perform(get("/api/v1/system/info").with(PLAIN_USER))
                .andExpect(jsonPath("$.defaultTimeZone").value("Europe/Berlin"));
    }

    @Test // FM-SET: every value type with its JSON type, read back typed by the domain
    void everyValueType_roundTrips() throws Exception {
        putSettings(ADMIN, entry("test.text", "\"Grüße\"", null), entry("test.integer", "42", null),
                entry("test.decimal", "12.25", null), entry("test.flag", "true", null),
                entry("test.choice", "\"SSL\"", null), entry("test.units", "[\"HOURS\",\"DAYS\"]", null),
                entry("test.time", "\"18:30\"", null), entry("general.weekStart", "\"SUNDAY\"", null),
                entry("general.colorScheme", "\"DARK\"", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.key == 'test.text')].value").value(contains("Grüße")))
                .andExpect(jsonPath("$[?(@.key == 'test.integer')].value").value(contains(42)))
                .andExpect(jsonPath("$[?(@.key == 'test.decimal')].value").value(contains(12.25)))
                .andExpect(jsonPath("$[?(@.key == 'test.flag')].value").value(contains(true)))
                .andExpect(jsonPath("$[?(@.key == 'test.units')].value[*]").value(contains("HOURS", "DAYS")))
                .andExpect(jsonPath("$[?(@.key == 'test.units')].enumName").value(contains("ChronoUnit")))
                .andExpect(jsonPath("$[?(@.key == 'test.choice')].allowedValues[*]")
                        .value(contains("STARTTLS", "SSL", "NONE")));

        assertThat(settings.value(TestSettings.TEXT)).isEqualTo("Grüße");
        assertThat(settings.value(TestSettings.INTEGER)).isEqualTo(42L);
        assertThat(settings.value(TestSettings.DECIMAL)).isEqualByComparingTo(new BigDecimal("12.25"));
        assertThat(settings.value(TestSettings.FLAG)).isTrue();
        assertThat(settings.value(TestSettings.CHOICE)).isEqualTo("SSL");
        assertThat(settings.value(TestSettings.UNITS)).isEqualTo(Set.of(ChronoUnit.HOURS, ChronoUnit.DAYS));
        assertThat(settings.value(TestSettings.TIME)).isEqualTo(LocalTime.of(18, 30));
        assertThat(settings.weekStart()).isEqualTo(java.time.DayOfWeek.SUNDAY);
        assertThat(settings.value(GeneralSettings.COLOR_SCHEME).name()).isEqualTo("DARK");
    }

    static Stream<Arguments> invalidValues() {
        return Stream.of(
                Arguments.of("general.timeZone", "\"Mars/Olympus\"", ErrorCodes.FIELD_TIME_ZONE_INVALID),
                Arguments.of("general.timeZone", "\"+02:00\"", ErrorCodes.FIELD_TIME_ZONE_INVALID),
                Arguments.of("general.timeZone", "7", ErrorCodes.FIELD_INVALID),
                Arguments.of("general.currency", "\"eur\"", ErrorCodes.FIELD_CURRENCY_INVALID),
                Arguments.of("general.currency", "\"XYZ\"", ErrorCodes.FIELD_CURRENCY_INVALID),
                Arguments.of("general.weekStart", "\"monday\"", ErrorCodes.FIELD_VALUE_NOT_ALLOWED),
                Arguments.of("general.colorScheme", "0", ErrorCodes.FIELD_INVALID),
                Arguments.of("test.text", "\"" + "x".repeat(21) + "\"", ErrorCodes.FIELD_TEXT_TOO_LONG),
                Arguments.of("test.text", "\"a\\u0000b\"", ErrorCodes.FIELD_TEXT_NOT_STORABLE),
                Arguments.of("test.integer", "\"42\"", ErrorCodes.FIELD_INVALID),
                Arguments.of("test.integer", "42.0", ErrorCodes.FIELD_INVALID),
                Arguments.of("test.integer", "0", ErrorCodes.FIELD_MIN),
                Arguments.of("test.integer", "101", ErrorCodes.FIELD_MAX),
                Arguments.of("test.decimal", "1.234", ErrorCodes.FIELD_TOO_MANY_DECIMALS),
                Arguments.of("test.decimal", "\"1.5\"", ErrorCodes.FIELD_INVALID),
                Arguments.of("test.flag", "\"true\"", ErrorCodes.FIELD_INVALID),
                Arguments.of("test.flag", "1", ErrorCodes.FIELD_INVALID),
                Arguments.of("test.choice", "\"ssl\"", ErrorCodes.FIELD_VALUE_NOT_ALLOWED),
                Arguments.of("test.units", "\"DAYS\"", ErrorCodes.FIELD_INVALID),
                Arguments.of("test.units", "[\"FORTNIGHTS\"]", ErrorCodes.FIELD_VALUE_NOT_ALLOWED),
                Arguments.of("test.time", "\"25:00\"", ErrorCodes.FIELD_TIME_OF_DAY_INVALID),
                Arguments.of("test.time", "{\"hour\":7}", ErrorCodes.FIELD_INVALID));
    }

    @ParameterizedTest // FM-SET, API-C-5: each value type refuses what does not fit, as field error
    @MethodSource("invalidValues")
    void invalidValue_isAFieldError(String key, String value, String code) throws Exception {
        putSettings(ADMIN, entry(key, value, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.errors[0].field").value("settings[0].value"))
                .andExpect(jsonPath("$.errors[0].code").value(code))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
        assertThat(repository.findByOwnerIdAndSettingKey(0L, key)).isEmpty();
    }

    @Test // Q-I18N-3: a limit in a message has the decimal separator of the message's language
    void limitInAMessage_isWrittenInItsLanguage() throws Exception {
        for (Map.Entry<String, String> expected : Map.of("de", "99,99", "en", "99.99").entrySet()) {
            mvc.perform(put(SETTINGS).with(ADMIN).header(HttpHeaders.ACCEPT_LANGUAGE, expected.getKey())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"settings\":[" + entry("test.decimal", "100", null) + "]}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].message").value(containsString(expected.getValue())));
        }
    }

    @Test // Q-NF-3: all or nothing; every invalid entry is reported
    void oneInvalidEntry_changesNothing() throws Exception {
        putSettings(ADMIN, entry("general.currency", "\"CHF\"", null), entry("general.timeZone", "\"Nowhere\"", null),
                entry("test.integer", "\"5\"", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[0].field").value("settings[1].value"))
                .andExpect(jsonPath("$.errors[1].field").value("settings[2].value"));

        assertThat(settings.currency()).isEqualTo(Currency.getInstance("EUR"));
        assertThat(repository.findByOwnerIdAndSettingKey(0L, "general.currency")).isEmpty();
    }

    @Test // Q-NF-3: a conflict in the second entry rolls back the first; M1-B0 (9): the conflicts are named
    void conflictInOneEntry_changesNothing() throws Exception {
        putSettings(ADMIN, entry("general.currency", "\"CHF\"", null), entry("test.integer", "5", 7L),
                entry("general.weekStart", "\"MONDAY\"", 2L))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION))
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[0].field").value("settings[1].version"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_CONCURRENT_MODIFICATION))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty())
                .andExpect(jsonPath("$.errors[1].field").value("settings[2].version"));

        assertThat(repository.findByOwnerIdAndSettingKey(0L, "general.currency")).isEmpty();
        assertThat(settings.currency()).isEqualTo(Currency.getInstance("EUR"));
    }

    @Test // FM-SET: unknown keys, per-user keys and repeated keys are field errors on the key
    void unknownAndRepeatedKeys_areFieldErrors() throws Exception {
        putSettings(ADMIN, entry("general.nothing", "1", null), entry("user.colorScheme", "\"DARK\"", null),
                entry("general.currency", "\"CHF\"", null), entry("general.currency", "\"USD\"", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[0].field").value("settings[0].key"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_SETTING_UNKNOWN))
                .andExpect(jsonPath("$.errors[1].field").value("settings[1].key"))
                .andExpect(jsonPath("$.errors[1].code").value(ErrorCodes.FIELD_SETTING_UNKNOWN))
                .andExpect(jsonPath("$.errors[2].field").value("settings[3].key"))
                .andExpect(jsonPath("$.errors[2].code").value(ErrorCodes.FIELD_SETTING_DUPLICATE));
    }

    @Test // API-C-5: a missing value of a normal setting, a missing key and a missing list
    void missingParts_areFieldErrors() throws Exception {
        putSettings(ADMIN, "{\"key\":\"general.currency\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("settings[0].value"))
                .andExpect(jsonPath("$.errors[0].code").value(ErrorCodes.FIELD_REQUIRED));
        putSettings(ADMIN, "{\"value\":\"CHF\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("settings[0].key"))
                .andExpect(jsonPath("$.errors[0].code").value("NOT_NULL"));
        mvc.perform(put(SETTINGS).with(ADMIN).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("settings"));
    }

    @Test // Q-SEC-5: changing a global setting needs its permission; nothing changes without it
    void changeWithoutPermission_isForbidden() throws Exception {
        putSettings(PLAIN_USER, entry("general.currency", "\"CHF\"", null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCodes.FORBIDDEN));
        putSettings(MASTERDATA_USER, entry("test.masterdataLimit", "3", null), entry("general.currency", "\"CHF\"",
                null))
                .andExpect(status().isForbidden());
        assertThat(repository.findByOwnerIdAndSettingKey(0L, "test.masterdataLimit")).isEmpty();

        putSettings(MASTERDATA_USER, entry("test.masterdataLimit", "3", null)).andExpect(status().isOk());
        assertThat(settings.value(TestSettings.MASTERDATA_LIMIT)).isEqualTo(3L);
    }

    @Test // API-C-6, Q-NF-2: the version of each entry must match the stored row, or "none" when there is none
    void staleVersions_areConflicts() throws Exception {
        putSettings(ADMIN, entry("test.integer", "5", 3L)).andExpect(status().isConflict());
        putSettings(ADMIN, entry("test.integer", "5", null)).andExpect(status().isOk());
        putSettings(ADMIN, entry("test.integer", "6", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        putSettings(ADMIN, entry("test.integer", "6", 0L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.key == 'test.integer')].version").value(contains(1)));
        putSettings(ADMIN, entry("test.integer", "null", 0L)).andExpect(status().isConflict());

        assertThat(settings.value(TestSettings.INTEGER)).isEqualTo(6L);
    }

    @Test // Q-NF-2, API-C-6 (review F5): A read v0; reset; B sets it again; A's v0 must not win
    void staleVersionAfterResetAndNewValue_isAConflict() throws Exception {
        putSettings(ADMIN, entry("test.integer", "20", null)).andExpect(status().isOk());
        long versionReadByA = currentVersion("test.integer");

        putSettings(ADMIN, entry("test.integer", "null", versionReadByA)).andExpect(status().isOk());
        Long afterReset = currentVersion("test.integer");
        putSettings(ADMIN, entry("test.integer", "30", afterReset)).andExpect(status().isOk());

        putSettings(ADMIN, entry("test.integer", "40", versionReadByA))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCodes.CONCURRENT_MODIFICATION));
        putSettings(ADMIN, entry("test.integer", "40", null)).andExpect(status().isConflict());
        assertThat(settings.value(TestSettings.INTEGER)).isEqualTo(30L);
        assertThat(afterReset).isEqualTo(versionReadByA + 1);
    }

    @Test // Q-SEC-10: the audit columns of setting name the acting user, also after a reset
    void change_recordsTheUser() throws Exception {
        TestSession first = users.loginWithPermissions(Permission.SETTINGS_ADMIN);
        TestSession second = users.loginWithPermissions(Permission.SETTINGS_ADMIN);
        putSettings(first, entry("test.flag", "true", null)).andExpect(status().isOk());
        putSettings(second, entry("test.flag", "null", 0L)).andExpect(status().isOk());

        Setting row = repository.findByOwnerIdAndSettingKey(0L, "test.flag").orElseThrow();
        assertThat(row.getCreatedBy()).isEqualTo(first.userId());
        assertThat(row.getUpdatedBy()).isEqualTo(second.userId());
    }

    @Test // API-BASE settings, Q-SEC-3 (review): scripts with a bearer token of an administrator may configure
    void globalSettings_canBeChangedWithABearerToken() throws Exception {
        TestToken script = users.tokenWithPermissions(Permission.SETTINGS_ADMIN);
        putSettings(script, entry("test.flag", "true", null)).andExpect(status().isOk());
        mvc.perform(get(SETTINGS).with(script)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.key == 'test.flag')].value").value(contains(true)));

        TestToken plain = users.tokenWithPermissions();
        putSettings(plain, entry("test.flag", "false", 0L)).andExpect(status().isForbidden());
    }

    @Test // Q-NF-2: two writers of the same setting with the same version: one wins, the other gets 409
    void parallelWritersOfTheSameSetting_oneWins() throws Exception {
        for (int round = 0; round < PARALLEL_ROUNDS; round++) {
            Long version = currentVersion("test.counterA");
            // Values new in every round: writing the stored value again changes nothing and is no conflict.
            String first = Integer.toString(2 * round + 1);
            String second = Integer.toString(2 * round + 2);
            List<Integer> statuses = ParallelRequests.run(List.of(
                    () -> putStatus(entry("test.counterA", first, version)),
                    () -> putStatus(entry("test.counterA", second, version))));

            assertThat(statuses).as("round %d", round).containsExactlyInAnyOrder(200, 409);
        }
    }

    @Test // FM-SET: the unique row per key also holds for global rows (user null) when both writers create it
    void parallelFirstWritesOfOneSetting_createOneRow() throws Exception {
        for (int round = 0; round < PARALLEL_ROUNDS; round++) {
            resetGlobalSettings();
            List<Integer> statuses = ParallelRequests.run(List.of(
                    () -> putStatus(entry("test.counterA", "1", null)),
                    () -> putStatus(entry("test.counterA", "2", null))));

            assertThat(statuses).as("round %d", round).containsExactlyInAnyOrder(200, 409);
            assertThat(repository.findAll().stream().filter(row -> row.getSettingKey().equals("test.counterA")))
                    .hasSize(1);
        }
    }

    @Test // M1-B0 (9), Q-NF-2: whoever loses the race for a first write learns which entries it was about
    void parallelFirstWrites_nameTheEntriesWritten() throws Exception {
        for (int round = 0; round < PARALLEL_ROUNDS; round++) {
            resetGlobalSettings();
            putSettings(ADMIN, entry("test.flag", "true", null)).andExpect(status().isOk());
            Long flag = currentVersion("test.flag");
            List<MockHttpServletResponse> responses = ParallelRequests.run(List.of(
                    () -> firstWrites("1", flag), () -> firstWrites("2", flag)));

            assertLoserIsToldTheEntries(responses, "settings[0].version", "settings[2].version");
        }
    }

    @Test // M1-B0 (9), Q-NF-2: the same for settings that have a stored value, with the version both have read
    void parallelChanges_nameTheEntriesWritten() throws Exception {
        putSettings(ADMIN, entry("test.counterA", "100", null), entry("test.flag", "true", null),
                entry("test.counterB", "100", null)).andExpect(status().isOk());
        for (int round = 0; round < PARALLEL_ROUNDS; round++) {
            Long counterA = currentVersion("test.counterA");
            Long flag = currentVersion("test.flag");
            Long counterB = currentVersion("test.counterB");
            String first = Integer.toString(2 * round + 1);
            String second = Integer.toString(2 * round + 2);
            List<MockHttpServletResponse> responses = ParallelRequests.run(List.of(
                    () -> change(first, counterA, flag, counterB), () -> change(second, counterA, flag, counterB)));

            assertLoserIsToldTheEntries(responses, "settings[0].version", "settings[2].version");
        }
    }

    private void assertLoserIsToldTheEntries(List<MockHttpServletResponse> responses, String... fields)
            throws Exception {
        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(200, 409);
        MockHttpServletResponse lost = responses.stream().filter(response -> response.getStatus() == 409)
                .findFirst().orElseThrow();
        JsonNode problem = json.readTree(lost.getContentAsString());
        assertThat(problem.path("code").asString()).isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION);
        assertThat(problem.path("errors")).extracting(error -> error.path("field").asString())
                .containsExactly(fields);
    }

    private MockHttpServletResponse firstWrites(String value, Long flagVersion) throws Exception {
        return change(value, null, flagVersion, null);
    }

    /** Changes both counters; the flag between them is sent with the value it has (no write, so no conflict). */
    private MockHttpServletResponse change(String value, Long counterA, Long flag, Long counterB) throws Exception {
        return putSettings(ADMIN, entry("test.counterA", value, counterA), entry("test.flag", "true", flag),
                entry("test.counterB", value, counterB)).andReturn().getResponse();
    }

    @Test // M1-B0 (9): an invalid entry wins over a stale one: 400 names it, the conflict shows with the next request
    void invalidAndStaleEntry_isAValidationErrorOfTheInvalidOne() throws Exception {
        putSettings(ADMIN, entry("test.integer", "5", 7L), entry("general.currency", "\"NOPE\"", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("settings[1].value"));
    }

    @Test // Q-NF-2: writers of different settings do not disturb each other
    void parallelWritersOfDifferentSettings_bothSucceed() throws Exception {
        for (int round = 0; round < PARALLEL_ROUNDS; round++) {
            Long versionA = currentVersion("test.counterA");
            Long versionB = currentVersion("test.counterB");
            String value = Integer.toString(round + 1);
            List<Integer> statuses = ParallelRequests.run(List.of(
                    () -> putStatus(entry("test.counterA", value, versionA)),
                    () -> putStatus(entry("test.counterB", value, versionB))));

            assertThat(statuses).as("round %d", round).containsExactly(200, 200);
            assertThat(settings.value(TestSettings.COUNTER_A)).isEqualTo(round + 1L);
            assertThat(settings.value(TestSettings.COUNTER_B)).isEqualTo(round + 1L);
        }
    }

    private Long currentVersion(String key) {
        return repository.findByOwnerIdAndSettingKey(0L, key).map(Setting::getVersion).orElse(null);
    }

    private int putStatus(String entry) throws Exception {
        return putSettings(ADMIN, entry).andReturn().getResponse().getStatus();
    }

    private ResultActions putSettings(RequestPostProcessor user, String... entries) throws Exception {
        return mvc.perform(put(SETTINGS).with(user).contentType(MediaType.APPLICATION_JSON)
                .content("{\"settings\":[" + String.join(",", entries) + "]}"));
    }

    private String entry(String key, String jsonValue, Long version) {
        JsonNode value = json.readTree(jsonValue);
        return "{\"key\":" + json.writeValueAsString(key) + ",\"value\":" + json.writeValueAsString(value)
                + ",\"version\":" + version + "}";
    }
}
