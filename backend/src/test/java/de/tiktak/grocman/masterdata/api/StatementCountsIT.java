package de.tiktak.grocman.masterdata.api;

import static de.tiktak.grocman.masterdata.api.MasterDataClient.body;
import static de.tiktak.grocman.masterdata.api.MasterDataClient.unique;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.PRODUCTS;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.id;
import static de.tiktak.grocman.masterdata.api.ProductFixtures.with;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import java.util.Map;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A list needs the same number of statements however many rows and however many different records they name: a lazy
 * reference is a proxy and is not loaded for its own sake (FM-U-1, FM-P-4).
 */
@IntegrationTest
class StatementCountsIT {

    private static final String CONVERSIONS = "/api/v1/unit-conversions";
    private static final int FEW = 2;
    private static final int MANY = 12;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private MasterDataClient api;
    private ProductFixtures fixtures;
    private long box;

    @BeforeEach
    void setUp() throws Exception {
        api = new MasterDataClient(mvc, json);
        fixtures = new ProductFixtures(api, units);
        box = id(api.create("/api/v1/units", with(UnitApi.unit(unique("Box"), UnitApi.unique("b")), "kind",
                "PACKAGE")));
    }

    /** A product bought in boxes with records of its own in every reference that a list could load by mistake. */
    private JsonNode product() throws Exception {
        return fixtures.createProduct("purchaseUnitId", box, "parentProductId", id(fixtures.createProduct()),
                "defaultStoreId", id(fixtures.store()), "defaultLocationId", id(fixtures.location()));
    }

    private String addBarcode(JsonNode product) throws Exception {
        String code = "S-" + UUID.randomUUID();
        Map<String, Object> barcode = body("barcode", code, "amount", 500, "unitId", fixtures.unit(ShippedUnit.GRAM),
                "storeId", id(fixtures.store()));
        api.create(PRODUCTS + "/" + id(product) + "/barcodes", barcode);
        return code;
    }

    private long statementsOf(String path, int rows) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            JsonNode answer = api.getJson(path);
            long statements = statistics.getPrepareStatementCount();
            assertThat(answer.path("content").size()).isEqualTo(rows);
            return statements;
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    /** Both pages are smaller than the total, so that both also need the count query. */
    private void assertSameForFewAndMany(String list) throws Exception {
        assertThat(statementsOf(list + "&size=" + MANY, MANY)).as(list)
                .isEqualTo(statementsOf(list + "&size=" + FEW, FEW));
    }

    @Test // FM-U-1: the conversions of the barcodes of 2 and of 12 products
    void conversionsOfManyProducts_needNoStatementPerProduct() throws Exception {
        for (int index = 0; index <= MANY; index++) {
            addBarcode(product());
        }

        assertSameForFewAndMany(CONVERSIONS + "?scope=BARCODE&unitId=" + box);
    }

    @Test // FM-U-1, FM-P-4: the conversions and the barcodes of one product, bought in 2 and in 12 stores
    void barcodesFromManyStores_needNoStatementPerStore() throws Exception {
        JsonNode product = product();
        for (int index = 0; index <= MANY; index++) {
            addBarcode(product);
        }

        assertSameForFewAndMany(CONVERSIONS + "?productId=" + id(product));
        assertSameForFewAndMany(PRODUCTS + "/" + id(product) + "/barcodes?sort=barcode");
    }

    @Test // FM-P-4, FM-P-5: a scan is answered with one statement
    void lookup_needsOneStatement() throws Exception {
        String code = addBarcode(product());

        assertThat(statementsOf("/api/v1/barcodes/" + code, 0)).isEqualTo(1);
    }
}
