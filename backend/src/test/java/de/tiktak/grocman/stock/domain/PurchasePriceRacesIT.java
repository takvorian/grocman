package de.tiktak.grocman.stock.domain;

import static de.tiktak.grocman.stock.api.StockClient.PRODUCTS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.GrocmanException;
import de.tiktak.grocman.masterdata.domain.BarcodeDraft;
import de.tiktak.grocman.masterdata.domain.InstallationCalendar;
import de.tiktak.grocman.masterdata.domain.PriceDraft;
import de.tiktak.grocman.masterdata.domain.ProductBarcodeService;
import de.tiktak.grocman.masterdata.domain.ProductPriceService;
import de.tiktak.grocman.masterdata.domain.PurchasePrices;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.stock.api.StockClient;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Prices of purchases while others change prices of the same product (FM-PR-2, FM-P-4, FM-BK-3, Q-NF-2). */
@IntegrationTest
class PurchasePriceRacesIT {

    private static final BookingHead HEAD = new BookingHead(null, null, null, BookingSource.SYSTEM);
    private static final LocalDate DAY = LocalDate.of(2026, 3, 10);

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
    private ReversalService reversals;
    @Autowired
    private ProductPriceService prices;
    @Autowired
    private ProductBarcodeService barcodes;
    @Autowired
    private InstallationCalendar calendar;
    @Autowired
    private PurchasePrices purchasePrices;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private StockClient stock;
    private HeldTransactions held;
    private JsonNode product;
    private JsonNode barcode;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        held = HeldTransactions.readCommitted(transactionManager);
        product = stock.product("purchaseUnitId", id(stock.packageUnit()));
        barcode = stock.barcode(product, 100);
    }

    /** One package at {@code price}; returns the transaction. */
    private long buy(String price) {
        return buy(price, DAY);
    }

    private long buy(String price, LocalDate day) {
        return purchases.book(new PurchaseDraft(HEAD, List.of(new PurchaseDraft.Line(id(product), id(barcode),
                BigDecimal.ONE, null, null, null, null, new BigDecimal(price), null, day, false, null, null, null,
                false)), true)).transaction().id();
    }

    /** The prices paid, in the order of recording, and the last price of the barcode. */
    private String prices() throws Exception {
        List<String> found = new ArrayList<>();
        stock.master(PRODUCTS + "/" + id(product) + "/prices?from=1900-01-01").get("entries").forEach(next ->
                found.add(next.at("/entry/packPrice").decimalValue().stripTrailingZeros().toPlainString()));
        JsonNode last = stock.master(PRODUCTS + "/" + id(product) + "/barcodes").at("/content/0/lastPrice");
        return found + " " + (last.isMissingNode() ? "-" : last.decimalValue().stripTrailingZeros().toPlainString());
    }

    @Test // FM-BK-3, FM-P-4: whichever comes first, the price of the reversed purchase goes and the other stays
    void purchaseAndReversalOfAnother_leaveThePriceOfThePurchase() throws Exception {
        long first = buy("1");
        held.race(() -> buy("2"), () -> reversals.reverse(first, HEAD));
        assertThat(prices()).isEqualTo("[2] 2");

        long latest = buy("3");
        held.race(() -> reversals.reverse(latest, HEAD), () -> buy("4"));
        assertThat(prices()).isEqualTo("[2, 4] 4");
    }

    @Test // FM-BK-3: the prices are withdrawn once
    void twoReversals_withdrawOnce() throws Exception {
        buy("1");
        long second = buy("2");

        held.race(() -> reversals.reverse(second, HEAD),
                () -> assertThatThrownBy(() -> reversals.reverse(second, HEAD)).isInstanceOfSatisfying(
                        GrocmanException.class, refused -> assertThat(refused.getCode())
                                .isEqualTo(ErrorCodes.ALREADY_REVERSED)));

        assertThat(prices()).isEqualTo("[1] 1");
    }

    @Test // FM-P-4: both are booked; the one that waited is recorded last, and its price stays
    void twoPurchasesOfABarcode_leaveThePriceOfTheSecond() throws Exception {
        held.race(() -> buy("1"), () -> buy("2"));
        assertThat(prices()).isEqualTo("[1, 2] 2");
    }

    /** Another last price, typed in by somebody who has seen the barcode before the race. */
    private void typePrice(String price) {
        barcodes.update(id(product), id(barcode), barcode.get("version").asLong(), new BarcodeDraft(
                barcode.get("barcode").asString(), new BigDecimal(100), stock.unit(ShippedUnit.GRAM), null,
                new BigDecimal(price), null));
    }

    @Test // FM-P-4, Q-NF-2: an edit that waited for a purchase is outdated (409); a purchase that waited is booked
    void purchaseAndAnEditOfItsBarcode_loseNothing() throws Exception {
        held.race(() -> buy("1", calendar.today()), () -> assertThatThrownBy(() -> typePrice("7"))
                .isInstanceOfSatisfying(GrocmanException.class, refused -> assertThat(refused.getCode())
                        .isEqualTo(ErrorCodes.CONCURRENT_MODIFICATION)));
        assertThat(prices()).isEqualTo("[1] 1");

        barcode = stock.master(PRODUCTS + "/" + id(product) + "/barcodes").at("/content/0");
        long[] bought = new long[1];
        held.race(() -> typePrice("7"), () -> bought[0] = buy("2", calendar.today()));
        assertThat(prices()).isEqualTo("[1, 2] 2");
        reversals.reverse(bought[0], HEAD);
        assertThat(prices()).isEqualTo("[1] 7");
    }

    @Test // FM-PR-2, FM-PR-3: a price entered by hand and a purchase of the same product
    void purchaseAndAManualPrice_areBothKept() throws Exception {
        PriceDraft manual = new PriceDraft(DAY, null, new BigDecimal("7"), BigDecimal.ONE,
                stock.unit(ShippedUnit.GRAM), id(barcode), false, null);

        held.race(() -> buy("1"), () -> prices.create(id(product), manual));
        assertThat(prices()).isEqualTo("[1, 7] 1");
        held.race(() -> prices.create(id(product), manual), () -> buy("2"));
        assertThat(prices()).isEqualTo("[1, 7, 7, 2] 2");
    }

    @Test // FM-PR-4, FM-BK-3: excluding an entry its purchase loses meanwhile
    void exclusionDuringTheReversal_findsNoEntry() throws Exception {
        long purchase = buy("1");
        JsonNode entry = stock.master(PRODUCTS + "/" + id(product) + "/prices?from=1900-01-01")
                .at("/entries/0/entry");
        List<Integer> status = new ArrayList<>();

        held.race(() -> reversals.reverse(purchase, HEAD), () -> {
            try {
                status.add(stock.patchJson(PRODUCTS + "/" + id(product) + "/prices/" + id(entry), body("version",
                        entry.get("version"), "excluded", true), StockClient.MASTER).andReturn().getResponse()
                        .getStatus());
            } catch (Exception failed) {
                throw new IllegalStateException(failed);
            }
        });

        assertThat(status).containsExactly(404);
        assertThat(prices()).isEqualTo("[] -");
    }

    @Test // FM-PR-2: prices are recorded and withdrawn only in the transaction of their booking
    void pricesWithoutABooking_areRefused() {
        assertThatThrownBy(() -> purchasePrices.withdraw(1)).isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> HeldTransactions.defaultIsolation(transactionManager)
                .race(() -> purchasePrices.withdraw(1), () -> { })).hasStackTraceContaining("READ_COMMITTED");
    }
}
