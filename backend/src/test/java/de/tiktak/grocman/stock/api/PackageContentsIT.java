package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.MASTER;
import static de.tiktak.grocman.stock.api.StockClient.PRODUCTS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * FM-U-3, FM-P-4, D40, D68: another purchase unit alone does not take the contents of the packages from what was
 * recorded in them, and refuses nothing else.
 */
@IntegrationTest
class PackageContentsIT {

    private static final String IN_USE = "PACKAGE_CONTENT_IN_USE";
    private static final String CONVERSIONS = "/api/v1/unit-conversions";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;

    private StockClient stock;
    private JsonNode pack;
    private JsonNode jar;
    private JsonNode product;
    private JsonNode barcode;
    private long gram;

    /** Kept in packs and bought in packs of 400 g. */
    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        pack = stock.packageUnit();
        jar = stock.packageUnit();
        gram = stock.unit(ShippedUnit.GRAM);
        productWith("stockUnitId", id(pack));
    }

    private void productWith(Object... namesAndValues) throws Exception {
        product = stock.product(namesAndValues);
        barcode = stock.barcode(product, 400);
    }

    private JsonNode buyPack(Object... more) throws Exception {
        Map<String, Object> line = body("productId", id(product), "productBarcodeId", id(barcode), "amount", 1,
                "unit", Long.toString(id(pack)));
        line.putAll(body(more));
        return stock.purchaseLines(List.of(line));
    }

    private JsonNode current() throws Exception {
        return stock.master(PRODUCTS + "/" + id(product));
    }

    /** The bulk change of the purchase unit, {@code null}: none any more. */
    private ResultActions change(Long purchaseUnitId, Object... more) throws Exception {
        Map<String, Object> change = body("id", id(product), "version", current().get("version"), "purchaseUnitId",
                purchaseUnitId);
        change.putAll(body(more));
        return stock.patchJson(PRODUCTS, body("products", List.of(change)), MASTER);
    }

    private ResultActions save(long purchaseUnitId) throws Exception {
        Map<String, Object> request = body("name", product.get("name"), "stockUnitId", id(pack), "purchaseUnitId",
                purchaseUnitId, "kind", "FOOD", "active", true, "stockTracked", true, "checkStockInRecipes", true,
                "freezable", true, "openedCountsAsMissing", false, "moveOnOpen", false, "dueType", "BEST_BEFORE",
                "neverExpires", false, "chillMode", "NONE", "keyIds", List.of(), "version",
                current().get("version"));
        return mvc.perform(MockMvcRequestBuilders.put(PRODUCTS + "/" + id(product)).with(MASTER)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request)));
    }

    /** The message names the unit, the product and the way out. */
    private void assertRefused(ResultActions result, String field) throws Exception {
        JsonNode problem = stock.assertProblem(result, 422, IN_USE);
        assertThat(WithdrawalClient.errors(problem)).containsExactly(field + ":" + IN_USE);
        assertThat(problem.at("/errors/0/message").asString()).contains(pack.get("name").asString(),
                product.get("name").asString(), "Keep", "first create a conversion for the product");
    }

    private void assertChangeRefused(Long purchaseUnitId) throws Exception {
        assertRefused(change(purchaseUnitId), "products[0].purchaseUnitId");
    }

    private JsonNode firstEntry(JsonNode booked) {
        return booked.at("/entries/0");
    }

    private void conversion(JsonNode of, JsonNode from, int grams) throws Exception {
        stock.createMaster(CONVERSIONS, "productId", id(of), "fromUnitId", id(from), "toUnitId", gram, "factor",
                grams);
    }

    @Test // FM-P-4, D68: the single save, the bulk change and the CSV import go through one rule
    void recordedPackages_refuseAnotherPurchaseUnit_whereverItIsSaved() throws Exception {
        buyPack("price", 2);

        assertRefused(save(id(jar)), "purchaseUnitId");
        assertChangeRefused(id(jar));
        assertChangeRefused(gram); // bought by weight: no unit stands for the package
        String[] file = {"id,purchaseUnit", id(product) + "," + jar.get("abbreviation").asString()};
        assertThat(WithdrawalClient.errors(stock.expect(stock.importProducts(true, file), 200).at("/rows/0")))
                .containsExactly("purchaseUnit:" + IN_USE);
        assertRefused(stock.importProducts(false, file), "rows[0].purchaseUnit");
        assertThat(current().has("purchaseUnit")).isFalse();

        stock.expect(save(id(pack)), 200); // names the unit that stands for the package anyway
        stock.expect(change(null), 200); // and so does the stock unit without it
    }

    @Test // FM-U-3, D68: what refuses is only what counts in the packages
    void nothingRecordedInThePackages_refusesNothing() throws Exception {
        stock.expect(change(id(jar)), 200); // nothing recorded at all

        productWith("purchaseUnitId", id(pack));
        stock.purchase("productId", id(product), "productBarcodeId", id(barcode), "amount", 1, "unit",
                Long.toString(id(pack)), "price", 2); // kept in grams: entry, booking and price count in them
        stock.expect(change(id(jar)), 200);

        productWith("stockUnitId", id(pack));
        stock.purchase("productId", id(product), "amount", 1, "unit", Long.toString(id(pack)), "price", 2);
        stock.expect(change(id(jar)), 200); // a pack of nobody knows what
    }

    @Test // FM-U-3, D68: a used-up entry and its bookings are read with the package too
    void usedUpStock_refusesTheChange() throws Exception {
        JsonNode bought = buyPack();
        new WithdrawalClient(stock).consume(WithdrawalClient.from(id(bought.at("/entries/0")), 1,
                pack.get("abbreviation").asString()));

        assertChangeRefused(id(jar));
    }

    @Test // FM-U-3, FM-BK-14, D68: a merge has emptied the barcode of the entry, its booking still counts in packs
    void bookingAlone_refusesTheChange() throws Exception {
        JsonNode packed = firstEntry(buyPack());
        JsonNode other = firstEntry(stock.purchase("productId", id(product), "amount", 1, "unit",
                Long.toString(id(pack))));
        Map<String, Object> merge = TransitionClient.merge(packed, other);
        merge.put("targetEntryId", id(packed));
        assertThat(packed.has("productBarcodeId")).isTrue();
        assertThat(firstEntry(new DivisionClient(mvc, json, units, users).book(TransitionClient.MERGES, merge))
                .has("productBarcodeId")).isFalse();

        assertChangeRefused(id(jar));
    }

    @Test // FM-U-3, FM-U-6, D68: bought when the product was kept in grams, the entry alone counts in packs now
    void entryAlone_refusesTheChange() throws Exception {
        productWith("purchaseUnitId", id(pack));
        buyPack();
        stock.expect(change(id(jar)), 200); // the booking counts in grams, as the entry still does
        stock.expect(change(id(pack)), 200);
        stock.expect(change(id(pack), "stockUnitId", id(pack)), 200);

        assertChangeRefused(id(jar));
    }

    @Test // FM-PR-6, D68: and so is a price without any stock; deleted, it refuses nothing any more
    void priceAlone_refusesTheChange() throws Exception {
        String prices = PRODUCTS + "/" + id(product) + "/prices";
        JsonNode price = stock.createMaster(prices, "date", "2026-01-05", "packPrice", 2, "packAmount", 1,
                "packUnitId", id(pack), "productBarcodeId", id(barcode));

        assertChangeRefused(id(jar));

        stock.expect(stock.deleteMaster(prices, price), 204);
        stock.expect(change(id(jar)), 200);
    }

    @Test // FM-U-6, D68: two saves cannot lose together what one of them may not: the history still counts in packs
    void historyFromBeforeAnotherStockUnit_refusesTheChange() throws Exception {
        buyPack("price", 2);
        stock.expect(change(id(pack), "stockUnitId", gram), 200);

        assertChangeRefused(null);
        assertChangeRefused(id(jar));
    }

    @Test // FM-U-3, D68: a conversion of the product that says the same is the way out, another one is none
    void ownConversion_keepsTheContents() throws Exception {
        buyPack("price", 2);
        conversion(product, pack, 400);

        stock.expect(change(id(jar)), 200);
        JsonNode history = stock.master(PRODUCTS + "/" + id(product) + "/prices?from=1900-01-01&unit=" + gram);
        assertThat(history.at("/entries/0/price").decimalValue()).isEqualByComparingTo("0.005");

        productWith("stockUnitId", id(pack));
        buyPack();
        conversion(product, pack, 500);
        assertChangeRefused(id(jar));
    }

    @Test // FM-U-3, D68: packages of different contents have no way out, so the message promises none
    void differentContents_noConversionReplacesThem() throws Exception {
        buyPack();
        barcode = stock.barcode(product, 500);
        buyPack();
        conversion(product, pack, 400);

        String message = stock.assertProblem(change(id(jar)), 422, IN_USE).at("/errors/0/message").asString();
        assertThat(message).contains("only if all these packages have the same content");
    }

    @Test // FM-U-3, D68: 1 g = 0.003333 pack is not 300 g per pack; said from the package it is
    void inexactConversion_isNoSubstitute() throws Exception {
        barcode = stock.barcode(product, 300);
        buyPack();
        JsonNode inexact = stock.createMaster(CONVERSIONS, "productId", id(product), "fromUnitId", gram, "toUnitId",
                id(pack), "factor", new BigDecimal("0.003333"));

        String message = stock.assertProblem(change(id(jar)), 422, IN_USE).at("/errors/0/message").asString();
        assertThat(message).contains("from 1 " + pack.get("name").asString() + " into exactly this content");

        stock.expect(stock.deleteMaster(CONVERSIONS, inexact), 204);
        conversion(product, pack, 300);
        stock.expect(change(id(jar)), 200);
    }

    @Test // FM-P-2, FM-U-3, D68: the parent counts that the product is to have
    void conversionOfTheNewParent_keepsTheContents() throws Exception {
        JsonNode parent = stock.product();
        conversion(parent, pack, 400);
        buyPack();

        assertChangeRefused(id(jar));
        stock.expect(change(id(jar), "parentProductId", id(parent)), 200);
    }

    @Test // FM-P-7: 400 as soon as anything else is wrong; a unit that does not exist is only that
    void otherErrors_areNamedAsWell() throws Exception {
        buyPack();

        stock.assertViolations(change(id(jar), "parentProductId", id(product)),
                "products[0].purchaseUnitId:" + IN_USE, "products[0].parentProductId:PARENT_IS_SELF");
        stock.assertViolations(change(Long.MAX_VALUE), "products[0].purchaseUnitId:UNIT_UNKNOWN");
    }
}
