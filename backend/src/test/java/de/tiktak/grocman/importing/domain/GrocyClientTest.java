package de.tiktak.grocman.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import de.tiktak.grocman.barcode.domain.LookupFailure;
import de.tiktak.grocman.barcode.domain.NetworkScope;
import de.tiktak.grocman.barcode.domain.WebAnswer;
import de.tiktak.grocman.barcode.domain.WebCall;
import de.tiktak.grocman.barcode.domain.WebFailure;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

/** FM-IMP-2: Grocy read through its API, against the recorded answers (research file, sections 2 and 3). */
class GrocyClientTest {

    private static final ObjectReader JSON = JsonMapper.builder().build().reader()
            .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    private final FakeGrocy grocy = new FakeGrocy();
    private final GrocyClient client = new GrocyClient(grocy, JSON, FakeGrocy.ADDRESS, FakeGrocy.KEY);

    @AfterEach
    void endTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    private GrocyConnectionStatus failure(Runnable reading) {
        return catchThrowableOfType(GrocyFailure.class, reading::run).status();
    }

    @Test // FM-IMP-2: the path of the address stays, the key is a header, the home network is allowed
    void systemInfo_isReadWithTheKeyInTheHeaderOnly() {
        assertThat(client.systemInfo().path("grocy_version").path("Version").asString()).isEqualTo("4.8.0");
        assertThat(client.timeZone()).contains("Europe/Berlin");
        assertThat(client.changedTime()).contains("2026-12-30 01:23:56");

        WebCall request = grocy.requests().getFirst();
        assertThat(request.address()).hasToString(FakeGrocy.ADDRESS + "/api/system/info");
        assertThat(request.headers()).containsEntry("GROCY-API-KEY", FakeGrocy.KEY);
        assertThat(request.scope()).isEqualTo(NetworkScope.HOME_NETWORK);
        assertThat(grocy.requests()).noneMatch(call -> call.address().toString().contains(FakeGrocy.KEY));
    }

    @Test // FM-P-9, FM-IMP-2: a picture as recorded, by the same rules as every other request
    void productPicture_isReadByItsName() {
        assertThat(client.productPicture(FakeGrocy.RECORDED_PICTURE))
                .isEqualTo(FakeGrocy.recorded("file-product-picture.png"));

        WebCall request = grocy.requests().getFirst();
        assertThat(request.address()).hasToString(
                FakeGrocy.ADDRESS + "/api/files/productpictures/azN2cTBob25pZy5wbmc=");
        assertThat(request.scope()).isEqualTo(NetworkScope.HOME_NETWORK);
        assertThat(request.maxBytes()).isEqualTo(10 * 1024 * 1024);
        assertThat(request.timeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(failure(() -> client.productPicture("gibt-es-nicht.png"))).isEqualTo(
                GrocyConnectionStatus.HTTP_ERROR);
    }

    @Test // FM-P-9: whatever a name contains, it stays one part of the path
    void productPicture_withAnyName_staysInItsPlace() {
        String name = "../../\u00ff\u00fe?key=1#.png"; // its Base64 contains a slash
        grocy.hasPicture(name, new byte[0]);

        assertThat(client.productPicture(name)).isEmpty();
        String address = grocy.requests().getFirst().address().toString();
        assertThat(address).startsWith(FakeGrocy.ADDRESS + "/api/files/productpictures/").contains("%2F");
        assertThat(address.substring(address.lastIndexOf('/') + 1)).doesNotContain("..", "?", "#");
    }

    @Test // W26.2: a wrong key as recorded
    void wrongKey_isAccessRefused() {
        GrocyClient wrong = new GrocyClient(grocy, JSON, FakeGrocy.ADDRESS, "wrong");

        assertThat(failure(wrong::systemInfo)).isEqualTo(GrocyConnectionStatus.ACCESS_REFUSED);
    }

    @ParameterizedTest // W26.2: what the status alone says (research file 2.2)
    @CsvSource({"401,ACCESS_REFUSED", "403,ACCESS_REFUSED", "302,REDIRECTED", "308,REDIRECTED", "404,NOT_GROCY",
        "500,HTTP_ERROR", "502,HTTP_ERROR", "204,HTTP_ERROR"})
    void status_decidesTheResult(int status, GrocyConnectionStatus expected) {
        grocy.answers(FakeGrocy.INFO, status, "");

        assertThat(failure(client::systemInfo)).isEqualTo(expected);
    }

    @ParameterizedTest // W26.2: something answers with 200, but it is no Grocy (or the path is wrong)
    @ValueSource(strings = {"", "<html><body>Sign in</body></html>", "[]", "{}", "42", "null",
        "{\"grocy_version\":\"4.8.0\"}", "{\"grocy_version\":"})
    void anotherAnswer_isNotGrocy(String body) {
        grocy.answers(FakeGrocy.INFO, 200, body);

        assertThat(failure(client::systemInfo)).isEqualTo(GrocyConnectionStatus.NOT_GROCY);
    }

    @ParameterizedTest // W26.2
    @CsvSource({"TIMEOUT,TIMEOUT", "TOO_LARGE,TOO_LARGE", "ADDRESS_REFUSED,ADDRESS_REFUSED",
        "UNREACHABLE,UNREACHABLE"})
    void noAnswer_namesTheReason(LookupFailure reason, GrocyConnectionStatus expected) {
        grocy.fails(FakeGrocy.INFO, reason);

        assertThat(failure(client::systemInfo)).isEqualTo(expected);
    }

    @Test // FM-IMP-2: a table longer than a page is read completely, each row once
    void rows_areReadPageByPage() {
        grocy.clear("products");
        LongStream.rangeClosed(1, 2 * GrocyClient.PAGE_SIZE + 5L).forEach(id -> grocy.add("products", 2 * id, "{}"));

        List<GrocyRow> rows = client.rows("products");

        assertThat(rows).extracting(GrocyRow::id).isEqualTo(
                LongStream.rangeClosed(1, 2 * GrocyClient.PAGE_SIZE + 5L).mapToObj(id -> 2 * id).toList());
        assertThat(grocy.requests()).extracting(call -> call.address().getQuery()).containsExactly(
                "query[]=id>0&order=id:asc&limit=1000", "query[]=id>2000&order=id:asc&limit=1000",
                "query[]=id>4000&order=id:asc&limit=1000");
    }

    @Test // FM-IMP-2: a full last page is followed by an empty one
    void fullLastPage_isFollowedByAnEmptyOne() {
        grocy.clear("products");
        LongStream.rangeClosed(1, GrocyClient.PAGE_SIZE).forEach(id -> grocy.add("products", id, "{}"));

        assertThat(client.rows("products")).hasSize(GrocyClient.PAGE_SIZE);
        assertThat(grocy.requests()).hasSize(2);
    }

    @Test // FM-IMP-2: a page larger than the limit is asked for in smaller ones
    void pageTooLarge_isReadInSmallerOnes() {
        GrocyClient narrow = new GrocyClient(request -> {
            WebAnswer answer = grocy.get(request);
            if (answer.body().length > 600) {
                throw new WebFailure(LookupFailure.TOO_LARGE);
            }
            return answer;
        }, JSON, FakeGrocy.ADDRESS, FakeGrocy.KEY);

        assertThat(narrow.rows("quantity_units")).extracting(GrocyRow::id)
                .isEqualTo(LongStream.rangeClosed(2, 15).boxed().toList());
    }

    @Test // FM-IMP-2: one row alone is too large
    void rowTooLarge_fails() {
        GrocyClient narrow = new GrocyClient(request -> {
            throw new WebFailure(LookupFailure.TOO_LARGE);
        }, JSON, FakeGrocy.ADDRESS, FakeGrocy.KEY);

        assertThat(failure(() -> narrow.rows("quantity_units"))).isEqualTo(GrocyConnectionStatus.TOO_LARGE);
    }

    @ParameterizedTest // FM-IMP-2: an answer that is no list of numbered rows in order never leads to an endless loop
    @ValueSource(strings = {"{}", "[{\"id\":2},{\"id\":2}]", "[{\"id\":0}]", "[{\"name\":\"x\"}]", "[1]"})
    void unexpectedRows_areRefused(String body) {
        grocy.answers("/api/objects/locations", 200, body);

        assertThat(failure(() -> client.rows("locations"))).isEqualTo(GrocyConnectionStatus.NOT_GROCY);
    }

    @Test // FM-IMP-2: a table this Grocy does not have, as recorded
    void unknownTable_isAnHttpError() {
        assertThat(failure(() -> client.rows("no_such_entity"))).isEqualTo(GrocyConnectionStatus.HTTP_ERROR);
    }

    @Test // research file 3.3: numbers, flags, empty values and references as Grocy writes them
    void row_readsTheValuesOfGrocy() {
        grocy.clear("products");
        grocy.add("products", 1, "{\"factor\":0.16666666666666666,\"small\":9.9999999999545e-06,\"huge\":1e999999999,"
                + "\"active\":0,\"freezer\":1,\"real\":true,\"name\":\" Zwiebeln \",\"empty\":null,\"group\":10,"
                + "\"none\":0,\"digits\":5}");

        GrocyRow row = client.rows("products").getFirst();

        assertThat(row.number("factor")).isEqualByComparingTo("0.16666666666666666");
        assertThat(row.number("small")).isEqualByComparingTo(new BigDecimal("0.0000099999999999545"));
        assertThat(row.number("huge")).isNull();
        assertThat(row.number("name")).isNull();
        assertThat(row.flag("active", true)).isFalse();
        assertThat(row.flag("freezer", false)).isTrue();
        assertThat(row.flag("real", false)).isTrue();
        assertThat(row.flag("absent", true)).isTrue();
        assertThat(row.text("name")).isEqualTo(" Zwiebeln ");
        assertThat(row.text("digits")).isEqualTo("5");
        assertThat(row.text("empty")).isNull();
        assertThat(row.text("absent")).isNull();
        assertThat(row.reference("group")).hasValue(10);
        assertThat(row.reference("none")).isEmpty();
        assertThat(row.reference("empty")).isEmpty();
    }

    @Test // FM-IMP-2: no database connection waits for Grocy
    void insideATransaction_readingIsRefused() {
        TransactionSynchronizationManager.setActualTransactionActive(true);

        assertThat(catchThrowableOfType(IllegalStateException.class, client::systemInfo)).isNotNull();
        assertThat(grocy.requests()).isEmpty();
    }

    @Test // Q-SEC-9: a failure names nothing of the request or the answer
    void failure_carriesOnlyTheReason() {
        grocy.answers(FakeGrocy.INFO, 500, "{\"error_message\":\"" + FakeGrocy.KEY + "\"}");

        GrocyFailure failure = catchThrowableOfType(GrocyFailure.class, client::systemInfo);

        assertThat(failure).hasMessage("HTTP_ERROR (HTTP 500)");
        assertThat(failure.httpStatus()).isEqualTo(500);
        assertThat(new String(FakeGrocy.recorded("error-wrong-key.txt"), StandardCharsets.UTF_8)).isEmpty();
    }

    @Test // Q-SEC-9: a text of Grocy that repeats the key is masked, and its row says so
    void textWithTheKey_isMasked() {
        grocy.clear("products");
        grocy.add("products", 1, "{\"name\":\"a " + FakeGrocy.KEY + " b\",\"other\":\"c\"}");
        grocy.add("products", 2, "{\"name\":\"c\"}");
        grocy.answers(FakeGrocy.CHANGED, 200, "{\"changed_time\":\"" + FakeGrocy.KEY + "\"}");

        List<GrocyRow> rows = client.rows("products");

        assertThat(rows.getFirst().text("name")).isEqualTo("a *** b");
        assertThat(rows).extracting(GrocyRow::holdsKey).containsExactly(true, false);
        assertThat(client.changedTime()).contains("***");
    }

    @ParameterizedTest // W26.2: whatever cannot be asked is a result, never an unexpected error
    @ValueSource(strings = {"http://a b", "http://[zz]"})
    void addressNoRequestCanBeSentTo_isRefused(String address) {
        GrocyClient lost = new GrocyClient(grocy, JSON, address, FakeGrocy.KEY);

        assertThat(failure(lost::systemInfo)).isEqualTo(GrocyConnectionStatus.ADDRESS_REFUSED);
    }
}
