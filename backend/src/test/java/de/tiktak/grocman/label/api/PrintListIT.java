package de.tiktak.grocman.label.api;

import static de.tiktak.grocman.label.api.LabelTestClient.LABELS;
import static de.tiktak.grocman.label.api.LabelTestClient.body;
import static de.tiktak.grocman.label.api.LabelTestClient.id;
import static de.tiktak.grocman.label.api.LabelTestClient.item;
import static de.tiktak.grocman.label.api.LabelTestClient.run;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assumptions.assumeThat;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.label.persistence.PrintListEntryRepository;
import de.tiktak.grocman.masterdata.domain.ProductService;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.security.domain.UserAdministrationService;
import de.tiktak.grocman.testsupport.HeldTransactions;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.ParallelRequests;
import de.tiktak.grocman.testsupport.TestDatabaseInitializer;
import de.tiktak.grocman.testsupport.TestSession;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The print list of a user (W27.1, W27.6). */
@IntegrationTest
class PrintListIT {

    private static final String LIST = LABELS + "/print-list";
    private static final String ENTRIES = LIST + "/entries";
    private static final int PARALLEL_REQUESTS = 4;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private UnitService units;

    @Autowired
    private ProductService products;

    @Autowired
    private TestUsers users;

    @Autowired
    private UserAdministrationService administration;

    @Autowired
    private PrintListEntryRepository entries;

    @Autowired
    private PlatformTransactionManager transactions;

    private LabelTestClient api;
    private TestSession user;

    @BeforeEach
    void setUp() throws Exception {
        api = new LabelTestClient(mvc, json, units);
        user = users.loginWithPermissions(Permission.MASTERDATA_READ);
    }

    private MockHttpServletResponse add(Object... items) throws Exception {
        return api.post(ENTRIES, body("items", List.of(items)), user);
    }

    private JsonNode list(TestSession of) throws Exception {
        return api.expect(api.get(LIST, of), 200);
    }

    @Test // W27.1, W27.6: added in order, copies of the same product add up, changed, removed, emptied
    void printList_lifecycle() throws Exception {
        assertThat(list(user).get("entries")).isEmpty();
        JsonNode lentils = api.product("labelText", "Linsen");
        JsonNode peas = api.product();

        api.expect(add(item(lentils, 2), item(peas, 1)), 200);
        JsonNode list = api.expect(add(item(lentils, 3)), 200);

        assertThat(list).isEqualTo(list(user));
        assertThat(list.get("totalLabels").asInt()).isEqualTo(6);
        assertThat(list.get("entries")).hasSize(2);
        JsonNode first = list.get("entries").get(0);
        assertThat(first.get("copies").asInt()).isEqualTo(5);
        assertThat(id(first.get("product"))).isEqualTo(id(lentils));
        assertThat(first.get("product").get("labelText").asString()).isEqualTo("Linsen");
        assertThat(first.get("product").get("version")).isEqualTo(lentils.get("version"));
        assertThat(list.get("entries").get(1).get("product").has("labelText")).isFalse();

        String path = ENTRIES + "/" + id(first);
        long version = first.get("version").asLong();
        JsonNode changed = api.expect(api.put(path, body("copies", 1, "version", version), user), 200);
        assertThat(changed.get("copies").asInt()).isEqualTo(1);
        api.expectProblem(api.put(path, body("copies", 9, "version", version), user), 409,
                ErrorCodes.CONCURRENT_MODIFICATION);
        api.expectProblem(api.delete(path + "?version=" + version, user), 409, ErrorCodes.CONCURRENT_MODIFICATION);
        assertThat(api.delete(path + "?version=" + changed.get("version").asLong(), user).getStatus())
                .isEqualTo(204);
        assertThat(list(user).get("entries")).hasSize(1);
        assertThat(api.delete(LIST, user).getStatus()).isEqualTo(204);
        assertThat(list(user).get("entries")).isEmpty();
    }

    @Test // W27.6: kept across sessions; nobody sees or changes the list of someone else
    void printList_belongsToItsUser() throws Exception {
        JsonNode entry = api.expect(add(item(api.product(), 2)), 200).get("entries").get(0);
        TestSession other = users.loginWithPermissions(Permission.MASTERDATA_READ, Permission.MASTERDATA_WRITE);

        assertThat(list(other).get("entries")).isEmpty();
        String path = ENTRIES + "/" + id(entry);
        api.expectProblem(api.put(path, body("copies", 1, "version", 0), other), 404, ErrorCodes.NOT_FOUND);
        api.expectProblem(api.delete(path + "?version=0", other), 404, ErrorCodes.NOT_FOUND);
        assertThat(api.delete(LIST, other).getStatus()).isEqualTo(204);
        assertThat(list(user).get("totalLabels").asInt()).isEqualTo(2);
    }

    @Test // W27.6, FM-P-8: a product in a print list can be deleted and disappears from it
    void deletedProducts_disappear() throws Exception {
        JsonNode deleted = api.product();
        JsonNode kept = api.product();
        api.expect(add(item(deleted, 1), item(kept, 1)), 200);

        api.deleteProduct(deleted);

        JsonNode list = list(user);
        assertThat(list.get("entries")).hasSize(1);
        assertThat(id(list.get("entries").get(0).get("product"))).isEqualTo(id(kept));
    }

    @Test // W27.6: the list goes with its user
    void deletedUser_takesTheListAlong() throws Exception {
        TestUsers.CreatedUser created = users.createUser(false, Permission.MASTERDATA_READ);
        user = users.login(created.username(), TestUsers.PASSWORD, false);
        api.expect(add(item(api.product(), 1)), 200);
        assertThat(entries.findByUserIdOrderById(created.id())).hasSize(1);

        administration.delete(created.id(), administration.get(created.id()).version());

        assertThat(entries.findByUserIdOrderById(created.id())).isEmpty();
    }

    @Test // W27.6: limits; a refused request adds nothing
    void invalidItems_areRefused() throws Exception {
        JsonNode product = api.product();
        api.expect(add(item(product, 499)), 200);
        api.expectViolations(add(item(product, 1), item(product, 1), body("productId", 0, "copies", 1)),
                "items[1].copies:MAX", "items[2].productId:UNKNOWN_ID");
        api.expectViolations(add(), "items:SIZE");
        api.expectViolations(add(item(product, 0)), "items[0].copies:MIN");
        assertThat(list(user).get("totalLabels").asInt()).isEqualTo(499);
        api.expect(add(item(product, 1)), 200);
        JsonNode entry = list(user).get("entries").get(0);
        api.expectViolations(api.put(ENTRIES + "/" + id(entry), body("copies", 501, "version", 1), user),
                "copies:MAX");
    }

    @Test // W27.6: at most 500 products
    void fullList_takesNoFurtherProduct() throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        for (int index = 0; index < 501; index++) {
            items.add(item(api.product(), 1));
        }
        api.expect(api.post(ENTRIES, body("items", items.subList(0, 500)), user), 200);

        api.expectViolations(add(items.getLast()), "items:PRINT_LIST_FULL");

        JsonNode list = api.expect(add(items.getFirst()), 200);
        assertThat(list.get("entries")).hasSize(500);
        assertThat(list.get("totalLabels").asInt()).isEqualTo(501);
    }

    @Test // W27.6: the same product added in several tabs at once: nothing is lost silently, never twice in the list
    void parallelAdditions_areAddedOrRefused() throws Exception {
        JsonNode product = api.product();

        List<MockHttpServletResponse> answers = ParallelRequests.run(PARALLEL_REQUESTS,
                () -> add(item(product, 1)));

        List<Integer> statuses = answers.stream().map(MockHttpServletResponse::getStatus).toList();
        assertThat(statuses).contains(200);
        for (MockHttpServletResponse answer : answers) {
            if (answer.getStatus() != 200) {
                api.expectProblem(answer, 409, ErrorCodes.CONCURRENT_MODIFICATION);
            }
        }
        JsonNode list = list(user);
        assertThat(list.get("entries")).hasSize(1);
        assertThat(list.get("totalLabels").asLong()).isEqualTo(statuses.stream().filter(status -> status == 200)
                .count());
    }

    @Test // W27.6: a product deleted while it is added: try again, and the product is named
    void productDeletion_racingWithTheAddition() throws Exception {
        assumeThat(System.getProperty(TestDatabaseInitializer.DATABASE_PROPERTY, "h2"))
                .as("H2's foreign keys do not wait for other transactions").isNotEqualTo("h2");
        JsonNode product = api.product();

        HeldTransactions.readCommitted(transactions).race(
                () -> products.delete(id(product), product.get("version").asLong()),
                () -> run(() -> api.expectProblem(add(item(product, 1)), 409, ErrorCodes.CONCURRENT_MODIFICATION)));

        api.expectViolations(add(item(product, 1)), "items[0].productId:UNKNOWN_ID");
    }

    @Test // W27.6: a product added between check and saving in another tab: only the constraint notices
    void sameProductAddedMeanwhile_isAConcurrentModification() throws Exception {
        JsonNode product = api.product();

        race(() -> api.expect(add(item(product, 1)), 200),
                () -> api.expectProblem(add(item(product, 1)), 409, ErrorCodes.CONCURRENT_MODIFICATION));

        assertThat(list(user).get("totalLabels").asInt()).isEqualTo(1);
    }

    @Test // W27.6: emptying wins over a change of an entry that is saved at the same moment
    void clearing_duringAChangeOfAnEntry() throws Exception {
        JsonNode entry = api.expect(add(item(api.product(), 1), item(api.product(), 1)), 200).get("entries").get(0);
        String path = ENTRIES + "/" + id(entry);

        race(() -> api.expect(api.put(path, body("copies", 5, "version", 0), user), 200), this::assertCleared);

        assertThat(list(user).get("entries")).isEmpty();
        api.expectProblem(api.put(path, body("copies", 6, "version", 1), user), 404, ErrorCodes.NOT_FOUND);
    }

    @Test // W27.6: emptied in two tabs at once, and once more: every answer is 204
    void clearing_twice() throws Exception {
        api.expect(add(item(api.product(), 1), item(api.product(), 1)), 200);

        race(this::assertCleared, this::assertCleared);
        assertCleared();

        api.expect(add(item(api.product(), 1), item(api.product(), 1)), 200);
        assertThat(ParallelRequests.run(PARALLEL_REQUESTS, () -> api.delete(LIST, user).getStatus()))
                .containsOnly(204);
        assertThat(list(user).get("entries")).isEmpty();
    }

    private void assertCleared() throws Exception {
        assertThat(api.delete(LIST, user).getStatus()).isEqualTo(204);
    }

    private void race(ThrowingCallable first, ThrowingCallable second) throws Exception {
        HeldTransactions.defaultIsolation(transactions).race(() -> run(first), () -> run(second));
    }
}
