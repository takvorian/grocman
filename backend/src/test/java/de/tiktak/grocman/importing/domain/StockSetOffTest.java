package de.tiktak.grocman.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.barcode.domain.SecretMask;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Stock below 0 in Grocy is set off against what it belongs to (FM-IMP-3, D84). */
class StockSetOffTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final long CELLAR = 5;
    private static final long PANTRY = 4;
    private static final long GARDEN = 7;

    private static GrocyStockRow row(long id, String stockId, double amount, long location) {
        ObjectNode row = JSON.createObjectNode().put("id", id).put("product_id", 1).put("stock_id", stockId)
                .put("amount", amount).put("location_id", location);
        return GrocyStockRow.read(List.of(new GrocyRow(id, row, new SecretMask(null, Map.of())))).getFirst();
    }

    /** Grocy says which stock it is, but not in a way that can be read. */
    private static GrocyStockRow unreadableStockId(long id, double amount) {
        GrocyStockRow row = row(id, null, amount, CELLAR);
        ((ObjectNode) row.row().properties()).putArray("stock_id").add("a");
        return row;
    }

    /** {@code id:amount} of what is imported, then {@code location:present/missing/imported} of what is said. */
    private static List<String> settled(GrocyStockRow... rows) {
        StockSetOff settled = StockSetOff.of(List.of(rows), Set.of("lost"));
        return Stream.of(settled.taken().stream().map(taken -> taken.row().id() + ":" + plain(taken.amount())),
                settled.contradictions().stream().map(found -> "at " + found.row().location() + ": "
                        + plain(found.present()) + "/" + plain(found.missing()) + "/" + plain(found.imported())),
                settled.unsure().stream().map(row -> row.id() + " unsure")).flatMap(texts -> texts).toList();
    }

    private static String plain(BigDecimal number) {
        return number.signum() == 0 ? "0" : number.stripTrailingZeros().toPlainString();
    }

    @Test // FM-IMP-3: nothing below 0: every row is what it is, also with one stock_id at one location
    void withoutNegativeRows_everyRowIsTaken() {
        assertThat(settled(row(12, "a", 400, CELLAR), row(13, "a", 300, CELLAR), row(14, "b", 0, PANTRY)))
                .containsExactly("12:400", "13:300", "14:0");
    }

    @Test // FM-IMP-3: the recorded case: 3 closed bottles and -1 opened one are 2 opened ones
    void sameLocation_becomesTheNegativeRow() {
        assertThat(settled(row(17, "a", 10, CELLAR), row(18, "a", -1, PANTRY), row(50, "a", 3, PANTRY)))
                .containsExactly("17:10", "18:2", "at 4: 3/-1/2");
    }

    @Test // FM-IMP-3: two rows below 0 at one location: the lower number says what the stock is
    void twoNegativeRows_lowestIdDecides() {
        assertThat(settled(row(9, "a", -1, PANTRY), row(8, "a", -0.5, PANTRY), row(3, "a", 4, PANTRY)))
                .containsExactly("8:2.5", "at 4: 4/-1.5/2.5");
    }

    @Test // FM-IMP-3: what is missing at one location is taken from the others, in the order of the numbers
    void remainder_isTakenFromOtherLocations() {
        assertThat(settled(row(1, "a", -5, PANTRY), row(2, "a", 2, PANTRY), row(3, "a", 1, GARDEN),
                row(4, "a", 6, CELLAR), row(5, "a", 7, GARDEN), row(6, "b", 9, CELLAR)))
                .containsExactly("4:4", "5:7", "6:9", "at 4: 2/-5/0", "at 7: 8/0/7", "at 5: 6/0/4");
    }

    @Test // FM-IMP-3: a remainder is also taken from a location that was set off by itself
    void remainder_isTakenFromASettledLocation() {
        assertThat(settled(row(1, "a", -2, PANTRY), row(2, "a", 5, CELLAR), row(3, "a", -1, CELLAR)))
                .containsExactly("3:2", "at 4: 0/-2/0", "at 5: 5/-1/2");
    }

    @Test // FM-IMP-3: a stock_id that comes to 0 or less is not there; other stock of the product is
    void nothingLeft_isNotImported() {
        assertThat(settled(row(1, "a", 3, CELLAR), row(2, "a", -3, PANTRY), row(3, "b", -1, PANTRY),
                row(4, "c", 2, PANTRY)))
                .containsExactly("4:2", "at 5: 3/0/0", "at 4: 0/-3/0", "at 4: 0/-1/0");
    }

    @Test // FM-IMP-3: rows without stock_id are by themselves, and what is below 0 belongs to nobody knows what
    void withoutStockId_everyRowIsByItself() {
        assertThat(settled(row(1, "", 3, CELLAR), row(2, "", -1, CELLAR))).containsExactly("1:3", "2 unsure");
    }

    @Test // FM-IMP-3, D86: it can be the counterpart of what is below 0: neither of them is set off, all others count
    void unreadableStockId_besideStockBelowZero_isUnsure() {
        assertThat(settled(unreadableStockId(1, 10), row(2, "a", -4, CELLAR), row(3, "a", 6, PANTRY),
                row(4, "b", 5, CELLAR), row(5, null, 7, CELLAR))).containsExactly("4:5", "5:7", "1 unsure",
                "2 unsure", "3 unsure");
        assertThat(settled(unreadableStockId(1, -4), row(2, "a", 10, CELLAR))).containsExactly("2:10", "1 unsure");
    }

    @Test // FM-IMP-3, D86: an amount that cannot be read could be below 0 as well
    void unreadableStockId_besideAnUnknownAmount_isUnsure() {
        GrocyStockRow unknown = row(2, "a", 1, CELLAR);
        ((ObjectNode) unknown.row().properties()).put("amount", "?");
        assertThat(settled(unreadableStockId(1, 10), GrocyStockRow.read(List.of(unknown.row())).getFirst()))
                .containsExactly("1 unsure", "2 unsure");
    }

    @Test // FM-IMP-3: without anything below 0 nobody needs it
    void unreadableStockId_alone_isTaken() {
        assertThat(settled(unreadableStockId(1, 10), row(2, "a", 3, CELLAR))).containsExactly("1:10", "2:3");
    }

    @Test // FM-IMP-3: whatever a stock_id is called, it never joins a row that has none
    void stockId_neverMeansARowWithoutOne() {
        assertThat(settled(row(1, "", 3, CELLAR), row(2, "#1", -1, CELLAR), row(3, null, 4, CELLAR)))
                .containsExactly("1:3", "3:4", "at 5: 0/-1/0");
    }

    @Test // FM-IMP-3: nobody knows what is left of a stock_id of which a row cannot be read
    void unreadableRow_makesItsStockIdUnsure() {
        GrocyStockRow unreadable = new GrocyStockRow(2, 1, "a", null, CELLAR, row(2, "a", 1, CELLAR).row());

        assertThat(settled(row(1, "a", 3, CELLAR), unreadable, row(3, "b", 4, CELLAR), row(4, "lost", 5, CELLAR)))
                .containsExactly("3:4", "1 unsure", "2 unsure", "4 unsure");
    }

    @Test // FM-IMP-3: without its location nobody knows from where a row below 0 has to be taken
    void locationThatIsMissing_isUnsureOnlyBesideOthers() {
        assertThat(settled(row(1, "a", 3, CELLAR), row(2, "a", -1, 0))).containsExactly("1 unsure", "2 unsure");
        assertThat(settled(row(1, "a", 3, 0), row(2, "a", -1, 0))).containsExactly("2:2", "at 0: 3/-1/2");
        assertThat(settled(row(1, "a", 3, CELLAR), row(2, "a", 1, 0))).containsExactly("1:3", "2:1");
    }

    @Test // FM-IMP-3: 0.30000000000000004 is 0.3; what is more than the noise of calculating stays
    void amount_isFreedOfNoise() {
        assertThat(row(1, "a", 0.1 + 0.2, CELLAR).amount()).isEqualByComparingTo("0.3");
        assertThat(row(1, "a", 0.33335, CELLAR).amount()).isEqualByComparingTo("0.33335");
    }
}
