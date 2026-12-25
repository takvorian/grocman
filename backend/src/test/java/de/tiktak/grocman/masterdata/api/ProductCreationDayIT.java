package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.MutableClock;
import de.tiktak.grocman.testsupport.TestUsers;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

/** "Created since" counts days in the time zone of the installation (W27.1, Q-NF-5), with a test clock. */
@IntegrationTest
class ProductCreationDayIT {

    private static final String TIME_ZONE = "general.timeZone";
    private static final Duration STORED_PRECISION = Duration.ofNanos(1_000);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private MutableClock clock;

    @Autowired
    private SettingRepository settingRows;

    @Autowired
    private SettingsService settings;

    private MasterDataClient api;
    private ProductFixtures fixtures;

    @TestConfiguration
    static class TestClock {

        @Bean
        MutableClock testClock() {
            return new MutableClock(Instant.parse("2026-01-01T12:00:00Z"));
        }
    }

    /** Neither UTC nor the time zone of the test JVM. */
    @BeforeEach
    void liveInNewYork() throws Exception {
        api = new MasterDataClient(mvc, json);
        fixtures = new ProductFixtures(api, units);
        api.expect(api.putJson("/api/v1/settings", body("settings", List.of(body("key", TIME_ZONE, "value",
                "America/New_York"))), TestUsers.withPermissions(Permission.SETTINGS_ADMIN)), 200);
    }

    @AfterEach
    void resetTheTimeZone() {
        settingRows.deleteAll(settingRows.findAll().stream().filter(row -> row.getOwnerId() == 0L).toList());
        settings.loadAtStart();
    }

    private long productCreatedAt(Instant time, String name) throws Exception {
        clock.advance(Duration.between(clock.instant(), time));
        return id(fixtures.createProduct("name", name));
    }

    /** The clocks change on 8 March and on 1 November 2026: these days have 23 and 25 hours. */
    @ParameterizedTest // W27.1, Q-NF-5: a day begins at midnight of the installation, also when the clocks change
    @CsvSource({"2026-01-15, 2026-01-15T05:00:00Z", "2026-03-08, 2026-03-08T05:00:00Z",
        "2026-03-09, 2026-03-09T04:00:00Z", "2026-11-01, 2026-11-01T04:00:00Z", "2026-11-02, 2026-11-02T05:00:00Z"})
    void createdSince_beginsAtLocalMidnight(String day, Instant midnight) throws Exception {
        String marker = unique("Day");
        productCreatedAt(midnight.minus(STORED_PRECISION), marker + " before");
        long first = productCreatedAt(midnight, marker + " first");
        long later = productCreatedAt(midnight.plus(Duration.ofMinutes(1)), marker + " later");

        assertThat(api.list(PRODUCTS + "?sort=id&q=" + marker + "&createdSince=" + day))
                .extracting(ProductFixtures::id).containsExactly(first, later);
    }
}
