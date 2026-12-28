package de.tiktak.grocman.label.api;

import static de.tiktak.grocman.label.api.LabelTestClient.PRODUCTS;
import static de.tiktak.grocman.label.api.LabelTestClient.READER;
import static de.tiktak.grocman.label.api.LabelTestClient.WRITER;
import static de.tiktak.grocman.label.api.LabelTestClient.body;
import static de.tiktak.grocman.label.api.LabelTestClient.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Resolving any scanned code (FM-QR-2, FM-QR-7, FM-P-4, A00.10). */
@IntegrationTest
class ScanIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    private LabelTestClient api;

    @BeforeEach
    void setUp() {
        api = new LabelTestClient(mvc, json, units);
    }

    private MockHttpServletResponse scan(String code) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.get("/api/v1/scan").param("code", code).with(READER)).andReturn()
                .getResponse();
    }

    @Test // FM-QR-2, FM-P-4: a barcode gives product and package, the same as GET /barcodes/{code}
    void barcode_givesProductAndPackage() throws Exception {
        JsonNode product = api.product("purchaseUnitId", units.findShipped(ShippedUnit.PACKAGE).orElseThrow().id());
        String code = "T-" + UUID.randomUUID().toString().substring(0, 13).toUpperCase();
        api.expect(api.post(PRODUCTS + "/" + id(product) + "/barcodes", body("barcode", code, "amount", 500, "unitId",
                units.findShipped(ShippedUnit.GRAM).orElseThrow().id(), "lastPrice", 1.99), WRITER), 201);

        JsonNode found = api.expect(scan(" " + code.toLowerCase() + "\n"), 200);

        JsonNode lookup = api.expect(api.get("/api/v1/barcodes/" + URLEncoder.encode(code, StandardCharsets.UTF_8),
                READER), 200);
        assertThat(found.get("product")).isEqualTo(lookup.get("product"));
        assertThat(id(found.get("product"))).isEqualTo(id(product));
        JsonNode pack = found.get("packageContent");
        assertThat(pack.get("barcode").asString()).isEqualTo(code);
        assertThat(pack.get("amount").decimalValue()).isEqualByComparingTo("500");
        assertThat(pack.get("unit").get("abbreviation").asString()).isEqualTo("g");
        assertThat(pack.get("lastPrice").decimalValue()).isEqualByComparingTo("1.99");
    }

    @Test // FM-QR-1, FM-QR-2: an own label gives the product without package, also an inactive one
    void ownLabel_givesTheProduct() throws Exception {
        JsonNode product = api.product("active", false);

        JsonNode found = api.expect(scan("GROCMAN:P:" + id(product)), 200);

        assertThat(found.size()).isEqualTo(1);
        assertThat(id(found.get("product"))).isEqualTo(id(product));
        assertThat(found.get("product").get("active").asBoolean()).isFalse();
        api.deleteProduct(product);
        api.expectProblem(scan("grocman:p:" + id(product)), 404, ErrorCodes.LABEL_NOT_FOUND);
    }

    @Test // FM-QR-2, FM-QR-7, FM-QR-8: labels nobody knows yet, and codes that are no label
    void unknownCodes_areNotFound() throws Exception {
        for (String label : new String[] {"grcy:p:1", "grocman:s:1", "grocman:l:1", "grocman:p:x"}) {
            api.expectProblem(scan(label), 404, ErrorCodes.LABEL_NOT_FOUND);
        }
        for (String other : new String[] {"4099999999990", "https://example.org/a?b=c", "?"}) {
            api.expectProblem(scan(other), 404, ErrorCodes.BARCODE_NOT_FOUND);
        }
        assertThat(api.get("/api/v1/scan", READER).getStatus()).isEqualTo(400);
        api.expectProblem(scan(""), 400, ErrorCodes.VALIDATION_FAILED); // API-C-5: an empty parameter
    }
}
