package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.PRODUCTS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.unique;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

/**
 * W05.4, FM-P-6: a page asks for a preview at every input, so previews of a product still run when it is created. They
 * change nothing, and they never make the creation fail.
 */
@IntegrationTest
class ProductPreviewRacesIT {

    private static final int ROUNDS = 60;
    /** The creation starts this much later, round by round: with the previews, or while they are under way. */
    private static final List<Integer> HEAD_STARTS_MILLIS = List.of(0, 5, 15);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;

    private StockClient stock;
    private RequestPostProcessor user;
    private long gram;
    private long location;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        user = stock.userWith(Permission.MASTERDATA_READ, Permission.MASTERDATA_WRITE, Permission.STOCK_BOOK);
        gram = stock.unit(ShippedUnit.GRAM);
        location = id(stock.location());
    }

    private int status(String path, Map<String, Object> request) throws Exception {
        return stock.post(path, request, null, user).andReturn().getResponse().getStatus();
    }

    private Callable<Integer> preview(Map<String, Object> creation, UnaryOperator<Map<String, Object>> previewOf) {
        Map<String, Object> request = previewOf.apply(new HashMap<>(creation));
        return () -> status(PRODUCTS + "/preview", request);
    }

    /** How often a creation got each status while two previews ran, each of what {@code previewOf} makes of it. */
    private Map<Integer, Integer> creations(Map<String, Object> more, UnaryOperator<Map<String, Object>> previewOf)
            throws Exception {
        Map<Integer, Integer> statuses = new TreeMap<>();
        for (int round = 0; round < ROUNDS; round++) {
            int headStart = HEAD_STARTS_MILLIS.get(round % HEAD_STARTS_MILLIS.size());
            Map<String, Object> request = body("name", unique("Raced"), "stockUnitId", gram, "defaultLocationId",
                    location, "barcodes", List.of(body("barcode", "S-" + UUID.randomUUID())), "initialStock",
                    List.of(body("amount", 1)));
            request.putAll(more);
            int created = ParallelRequests.run(List.of(preview(request, previewOf), preview(request, previewOf), () -> {
                TimeUnit.MILLISECONDS.sleep(headStart);
                return status(PRODUCTS, request);
            })).getLast();
            statuses.merge(created, 1, Integer::sum);
        }
        return statuses;
    }

    private static Map<String, Object> withOtherName(Map<String, Object> request) {
        request.put("name", unique("Other"));
        return request;
    }

    private static Map<String, Object> withoutBarcodes(Map<String, Object> request) {
        request.remove("barcodes");
        return request;
    }

    @Test
    void previewsOfTheSameName_neverRefuseTheCreation() throws Exception {
        assertThat(creations(Map.of(), ProductPreviewRacesIT::withoutBarcodes)).isEqualTo(Map.of(201, ROUNDS));
    }

    @Test
    void previewsOfTheSameBarcode_neverRefuseTheCreation() throws Exception {
        assertThat(creations(Map.of(), ProductPreviewRacesIT::withOtherName)).isEqualTo(Map.of(201, ROUNDS));
    }

    @Test
    void previewsOfTheSameRequest_neverRefuseTheCreation() throws Exception {
        assertThat(creations(Map.of(), UnaryOperator.identity())).isEqualTo(Map.of(201, ROUNDS));
    }

    @Test // FM-P-2: a creation locks the parent
    void previewsBelowTheSameParent_neverRefuseTheCreation() throws Exception {
        assertThat(creations(Map.of("parentProductId", id(stock.product())), UnaryOperator.identity()))
                .isEqualTo(Map.of(201, ROUNDS));
    }
}
