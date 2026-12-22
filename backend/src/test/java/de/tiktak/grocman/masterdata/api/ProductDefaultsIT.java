package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.LOCATIONS;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.WRITER;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.setting.persistence.SettingRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** FM-P-1, FM-SET: the stock unit and the default location of a new product come from the settings. */
@IntegrationTest
class ProductDefaultsIT {

    private static final String SETTINGS = "/api/v1/settings";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private SettingRepository settingRows;

    @Autowired
    private SettingsService settings;

    private MasterDataClient api;
    private ProductFixtures fixtures;

    @BeforeEach
    void setUp() {
        api = new MasterDataClient(mvc, json);
        fixtures = new ProductFixtures(api, units);
        resetGlobalSettings();
    }

    @AfterEach
    void resetGlobalSettings() {
        settingRows.deleteAll(settingRows.findAll().stream().filter(row -> row.getOwnerId() == 0L).toList());
        settings.loadAtStart();
    }

    private void setDefaults(long unitId, long locationId) throws Exception {
        api.expect(api.putJson(SETTINGS, body("settings", List.of(
                body("key", "stock.defaultUnitId", "value", unitId),
                body("key", "stock.defaultLocationId", "value", locationId))),
                TestUsers.withPermissions(Permission.SETTINGS_ADMIN)), 200);
    }

    @Test // FM-P-1: with a default unit the name is enough; what the request names wins
    void missingUnitAndLocation_comeFromTheSettings() throws Exception {
        JsonNode location = fixtures.location();
        JsonNode other = fixtures.location();
        setDefaults(fixtures.unit(ShippedUnit.PIECE), id(location));

        JsonNode product = api.create(PRODUCTS, body("name", unique("Egg")));
        assertThat(id(product.get("stockUnit"))).isEqualTo(fixtures.unit(ShippedUnit.PIECE));
        assertThat(id(product.get("defaultLocation"))).isEqualTo(id(location));

        JsonNode named = fixtures.createProduct("defaultLocationId", id(other));
        assertThat(id(named.get("stockUnit"))).isEqualTo(fixtures.unit(ShippedUnit.GRAM));
        assertThat(id(named.get("defaultLocation"))).isEqualTo(id(other));

        // an update sets exactly what it says
        JsonNode updated = api.expect(api.putJson(PRODUCTS + "/" + id(product), fixtures.update(product), WRITER), 200);
        assertThat(updated.get("defaultLocation")).isNull();
    }

    @Test // FM-P-1: a form that has shown the defaults can leave them out
    void useDefaultsFalse_takesTheRequestAsItIs() throws Exception {
        setDefaults(fixtures.unit(ShippedUnit.PIECE), id(fixtures.location()));

        assertThat(fixtures.createProduct("useDefaults", false).get("defaultLocation")).isNull();
        fixtures.assertViolations(api.postJson(PRODUCTS, body("name", unique("Egg"), "useDefaults", false), WRITER),
                "stockUnitId:NOT_NULL");
    }

    @Test // FM-P-1: a default that is inactive or gone counts as none
    void unusableDefaults_countAsNone() throws Exception {
        JsonNode location = fixtures.location();
        setDefaults(999_999_999L, id(location));
        api.expect(api.putJson(LOCATIONS + "/" + id(location), body("name", location.get("name").asString(), "type",
                "NORMAL", "active", false, "version", 0), WRITER), 200);

        assertThat(fixtures.createProduct().get("defaultLocation")).isNull();
        fixtures.assertViolations(api.postJson(PRODUCTS, body("name", unique("Egg")), WRITER), "stockUnitId:NOT_NULL");
    }
}
