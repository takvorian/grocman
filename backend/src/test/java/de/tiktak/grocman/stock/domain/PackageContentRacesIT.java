package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.ChillMode;
import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.PriceDraft;
import de.tiktak.grocman.masterdata.domain.ProductAmounts;
import de.tiktak.grocman.masterdata.domain.ProductBehaviour;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductKind;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.ProductPriceService;
import de.tiktak.grocman.masterdata.domain.ProductService;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** FM-P-4, D68, Q-NF-2: another purchase unit while the first package of the product is booked or priced. */
@IntegrationTest
class PackageContentRacesIT {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;
    @Autowired
    private PurchaseService purchases;
    @Autowired
    private ProductService products;
    @Autowired
    private ProductPriceService prices;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private StockClient stock;
    private HeldTransactions held;
    private JsonNode pack;
    private JsonNode jar;
    private JsonNode product;
    private JsonNode barcode;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        held = HeldTransactions.readCommitted(transactionManager);
        pack = stock.packageUnit();
        jar = stock.packageUnit();
        product = stock.product("stockUnitId", id(pack));
        barcode = stock.barcode(product, 400);
    }

    private void buyPack() {
        purchases.book(new PurchaseDraft(new BookingHead(null, null, null, BookingSource.SYSTEM),
                List.of(new PurchaseDraft.Line(id(product), id(barcode), BigDecimal.ONE, Long.toString(id(pack)), null,
                        null, null, null, null, null, false, null, null, null, false)), true));
    }

    private void buyInJars() {
        products.update(id(product), product.get("version").asLong(), new ProductDraft(product.get("name").asString(),
                null, ProductKind.FOOD, null, true, new ProductLinks(null, null, id(pack), id(jar), null, null,
                        product.at("/defaultLocation/id").asLong(), null, null), ProductBehaviour.DEFAULT,
                new ProductAmounts(null, null, null), new ShelfLife(DueType.BEST_BEFORE, false, null, null, null, null,
                        ChillMode.NONE, null), null, List.of()));
    }

    private void recordPriceOfPack() {
        prices.create(id(product), new PriceDraft(LocalDate.of(2026, 1, 5), null, BigDecimal.TWO, BigDecimal.ONE,
                id(pack), id(barcode), false, null));
    }

    private void assertChangeRefused() {
        assertThatThrownBy(this::buyInJars).isInstanceOfSatisfying(BusinessRuleException.class,
                refused -> assertThat(refused.getCode()).isEqualTo(ErrorCodes.PACKAGE_CONTENT_IN_USE));
    }

    private int recordedPrices() throws Exception {
        return stock.master(StockClient.PRODUCTS + "/" + id(product) + "/prices?from=1900-01-01").get("entries").size();
    }

    private String packageUnit() throws Exception {
        return stock.master("/api/v1/unit-conversions?scope=BARCODE&productId=" + id(product))
                .at("/content/0/fromUnit/name").asString();
    }

    private int entries() throws Exception {
        return stock.expect(stock.getAs(StockClient.ENTRIES + "?productId=" + id(product), stock.user()), 200)
                .get("totalElements").asInt();
    }

    @Test // the change waits for the booking, sees its entry and is refused: the pack keeps its 400 g
    void bookingFirst_refusesTheChange() throws Exception {
        held.race(this::buyPack, this::assertChangeRefused);

        assertThat(packageUnit()).isEqualTo(pack.get("name").asString());
        assertThat(entries()).isEqualTo(1);
    }

    @Test // the booking waits for the change: nothing was recorded that could lose its content
    void changeFirst_isSaved() throws Exception {
        held.race(this::buyInJars, this::buyPack);

        assertThat(packageUnit()).isEqualTo(jar.get("name").asString());
        assertThat(entries()).isEqualTo(1);
    }

    @Test // FM-PR-6: likewise for a price without any stock
    void priceFirst_refusesTheChange() throws Exception {
        held.race(this::recordPriceOfPack, this::assertChangeRefused);

        assertThat(packageUnit()).isEqualTo(pack.get("name").asString());
        assertThat(recordedPrices()).isEqualTo(1);
    }

    @Test // FM-PR-6
    void changeBeforeThePrice_isSaved() throws Exception {
        held.race(this::buyInJars, this::recordPriceOfPack);

        assertThat(packageUnit()).isEqualTo(jar.get("name").asString());
        assertThat(recordedPrices()).isEqualTo(1);
    }
}
