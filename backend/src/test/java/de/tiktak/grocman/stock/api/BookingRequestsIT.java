package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.PURCHASES;
import static de.tiktak.grocman.stock.api.StockClient.TRANSACTIONS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Repeated booking requests (FM-BK-6, API-C-7). */
@IntegrationTest
class BookingRequestsIT {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;

    private StockClient stock;
    private JsonNode product;
    private Map<String, Object> request;

    @BeforeEach
    void setUp() throws Exception {
        stock = new StockClient(mvc, json, units, users);
        product = stock.product();
        request = body("lines", List.of(body("productId", id(product), "amount", 250, "unit", "g", "price", 1.99)));
    }

    private MockHttpServletResponse send(Map<String, Object> body, String key) throws Exception {
        return stock.post(PURCHASES, body, key, stock.user()).andReturn().getResponse();
    }

    private int entries() throws Exception {
        return stock.expect(stock.getAs(ENTRIES + "?productId=" + id(product), stock.user()), 200)
                .get("totalElements").asInt();
    }

    @Test // FM-BK-6: same status, same body, one booking; the case of the UUID does not matter
    void repetition_returnsTheFirstAnswer() throws Exception {
        String key = newKey();

        MockHttpServletResponse first = send(request, key);
        MockHttpServletResponse second = send(request, key.toUpperCase(Locale.ROOT));

        assertThat(first.getStatus()).isEqualTo(200);
        assertThat(second.getStatus()).isEqualTo(200);
        assertThat(second.getContentAsByteArray()).isEqualTo(first.getContentAsByteArray());
        assertThat(second.getContentType()).isEqualTo(first.getContentType());
        assertThat(entries()).isEqualTo(1);
    }

    @Test // FM-BK-6: repetitions that arrive at once wait for the first and get its answer
    void repetitionsAtOnce_bookOnce() throws Exception {
        String key = newKey();

        List<String> answers = ParallelRequests.run(4, () -> {
            MockHttpServletResponse answer = send(request, key);
            return answer.getStatus() + answer.getContentAsString();
        });

        assertThat(answers).allMatch(answer -> answer.startsWith("200")).containsOnly(answers.getFirst());
        assertThat(entries()).isEqualTo(1);
    }

    @Test // FM-BK-6, Q-NF-2: an app that sends its waiting bookings together: none waits for, or refuses, another
    void differentBookingsOfOneUserAtOnce_areAllBooked() throws Exception {
        List<Callable<Integer>> bookings = new ArrayList<>();
        for (int index = 0; index < 8; index++) {
            Map<String, Object> purchase = body("lines", List.of(body("productId", id(stock.product()), "amount", 1,
                    "unit", "g")));
            bookings.add(() -> send(purchase, newKey()).getStatus());
        }

        assertThat(ParallelRequests.run(bookings)).containsOnly(200);
    }

    @Test // FM-BK-6: another body or another operation with the same key
    void sameKeyForAnotherRequest_isRefused() throws Exception {
        String key = newKey();
        JsonNode booked = json.readTree(send(request, key).getContentAsString());
        request.put("note", "changed");

        stock.assertProblem(stock.post(PURCHASES, request, key, stock.user()), 409, "IDEMPOTENCY_KEY_REUSED");
        stock.assertProblem(stock.post(TRANSACTIONS + "/" + id(booked.get("transaction")) + "/reversal", body(), key,
                stock.user()), 409, "IDEMPOTENCY_KEY_REUSED");
        assertThat(entries()).isEqualTo(1);
    }

    @Test // FM-BK-6: a refused request leaves nothing behind, so its key can be used again
    void failedRequest_leavesNoKeyBehind() throws Exception {
        String key = newKey();
        Map<String, Object> wrong = body("lines", List.of(body("productId", id(product), "amount", 1, "unit",
                "ml")));

        stock.assertViolations(stock.post(PURCHASES, wrong, key, stock.user()),
                "lines[0].unit:CONVERSION_NOT_FOUND");
        assertThat(entries()).isZero();
        assertThat(send(request, key).getStatus()).isEqualTo(200);
        assertThat(entries()).isEqualTo(1);
    }

    @Test // FM-BK-6: keys of different users are independent
    void sameKeyOfAnotherUser_books() throws Exception {
        String key = newKey();
        send(request, key);

        stock.expect(stock.post(PURCHASES, request, key, users.loginWithPermissions(Permission.STOCK_BOOK)), 200);

        assertThat(entries()).isEqualTo(2);
    }

    @Test // FM-BK-6: required for every caller
    void missingOrMalformedKey_isAFieldError() throws Exception {
        long transaction = id(json.readTree(send(request, newKey()).getContentAsString()).get("transaction"));

        stock.assertViolations(stock.post(PURCHASES, request, null, stock.user()), "Idempotency-Key:REQUIRED");
        stock.assertViolations(stock.post(PURCHASES, request, "1234", stock.user()), "Idempotency-Key:INVALID");
        stock.assertViolations(stock.post(TRANSACTIONS + "/" + transaction + "/reversal", body(), null, stock.user()),
                "Idempotency-Key:REQUIRED");
        assertThat(entries()).isEqualTo(1);
    }

    @Test // FM-BK-3, FM-BK-6: a reversal repeated is answered, not refused as already reversed
    void repeatedReversal_returnsTheFirstAnswer() throws Exception {
        long transaction = id(json.readTree(send(request, newKey()).getContentAsString()).get("transaction"));
        String path = TRANSACTIONS + "/" + transaction + "/reversal";
        String key = newKey();

        JsonNode first = stock.expect(stock.post(path, body(), key, stock.user()), 200);

        assertThat(stock.expect(stock.post(path, body(), key, stock.user()), 200)).isEqualTo(first);
        stock.assertProblem(stock.post(path, body(), newKey(), stock.user()), 409, "ALREADY_REVERSED");
    }

    @Test // FM-BK-3, FM-BK-6: the transaction in the path is part of the request, although the bodies are equal
    void sameKeyForTheReversalOfAnotherTransaction_isRefused() throws Exception {
        long first = id(json.readTree(send(request, newKey()).getContentAsString()).get("transaction"));
        long second = id(json.readTree(send(request, newKey()).getContentAsString()).get("transaction"));
        String key = newKey();
        stock.expect(stock.post(TRANSACTIONS + "/" + first + "/reversal", body(), key, stock.user()), 200);

        stock.assertProblem(stock.post(TRANSACTIONS + "/" + second + "/reversal", body(), key, stock.user()), 409,
                "IDEMPOTENCY_KEY_REUSED");

        assertThat(stock.transaction(second).has("reversedByTransactionId")).isFalse();
    }

    @Test // FM-BK-6: a user deleted while the request ran
    void userWhoIsGone_booksNothing() throws Exception {
        stock.assertProblem(stock.post(PURCHASES, request, newKey(),
                TestUsers.withPermissions(Permission.STOCK_BOOK)), 409, "CONCURRENT_MODIFICATION");

        assertThat(entries()).isZero();
    }
}
