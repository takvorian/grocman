package de.tiktak.grocman.stock.api;

import static de.tiktak.grocman.stock.api.DivisionClient.BOOKED_AT;
import static de.tiktak.grocman.stock.api.DivisionClient.DAY;
import static de.tiktak.grocman.stock.api.StockClient.ENTRIES;
import static de.tiktak.grocman.stock.api.StockClient.TRANSACTIONS;
import static de.tiktak.grocman.stock.api.StockClient.body;
import static de.tiktak.grocman.stock.api.StockClient.decimal;
import static de.tiktak.grocman.stock.api.StockClient.id;
import static de.tiktak.grocman.stock.api.StockClient.newKey;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.security.domain.Permission;
import de.tiktak.grocman.stock.domain.StockEntryBulkService;
import de.tiktak.grocman.testsupport.IntegrationTest;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Many stock entries changed by one request (W06.6), booked by the rules of FM-BK-11 and FM-BK-16. */
@IntegrationTest
class StockEntryTableIT {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private UnitService units;
    @Autowired
    private TestUsers users;
    @Autowired
    private BookingKeyService keys;

    private DivisionClient client;
    private StockClient stock;
    private JsonNode product;
    private long reason;

    @BeforeEach
    void setUp() throws Exception {
        client = new DivisionClient(mvc, json, units, users);
        stock = client.stock();
        product = stock.product("dueDaysAfterFreezing", 90, "chillMode", "DAYS_BEFORE_DUE", "chillDays", 2);
        reason = keys.findShipped(ShippedKey.INVENTORY_REASON_COUNT_CORRECTION).orElseThrow().id();
    }

    private JsonNode entry(Object... more) throws Exception {
        Map<String, Object> line = body("dueDate", "2026-06-01", "chillFrom", "2026-05-20");
        line.putAll(body(more));
        return client.entry(product, line.entrySet().stream()
                .flatMap(field -> Stream.of(field.getKey(), field.getValue())).toArray());
    }

    private static Map<String, Object> edit(JsonNode entry, Object... changes) {
        Map<String, Object> edit = body("stockEntryId", id(entry), "version", entry.get("version"));
        edit.putAll(body(changes));
        return edit;
    }

    /** With the key a correction needs. */
    private Map<String, Object> table(Object... edits) {
        return body("entries", List.of(edits), "correctionKeyId", reason, "occurredAt", BOOKED_AT.toString());
    }

    private ResultActions send(Map<String, Object> request) throws Exception {
        return stock.patchWithKey(ENTRIES, request, newKey(), stock.user());
    }

    private ResultActions sendPreview(Map<String, Object> request) throws Exception {
        return stock.patchWithKey(ENTRIES + "?preview=true", request, null, stock.user());
    }

    /** Saves; the preview promised the very result and changed nothing. */
    private JsonNode save(Map<String, Object> request) throws Exception {
        JsonNode answered = stock.expect(sendPreview(request), 200);
        assertThat(answered.get("transactions")).isEmpty();
        assertThat(answered.get("entries")).isEmpty();
        JsonNode preview = answered.get("preview");
        JsonNode saved = stock.expect(send(request), 200);
        assertThat(saved.has("preview")).isFalse();
        for (int index = 0; index < saved.get("entries").size(); index++) {
            JsonNode after = saved.get("entries").get(index);
            JsonNode promised = preview.get("entries").get(index);
            assertThat(promised.get("stockEntryId").asLong()).isEqualTo(id(after));
            for (String field : List.of("location", "dueDate", "chillFrom", "frozenOn", "containerType", "note")) {
                assertThat(promised.get(field)).as(field).isEqualTo(after.get(field));
            }
            assertThat(promised.has("tareWeight")).isEqualTo(after.has("tareWeight"));
            assertThat(stock.entry(id(after))).isEqualTo(after);
        }
        List<String> types = new ArrayList<>();
        saved.get("transactions").forEach(booked -> types.add(booked.get("type").asString()));
        assertThat(types.contains("TRANSFER")).isEqualTo(preview.has("transfer"));
        assertThat(types.contains("INVENTORY")).isEqualTo(preview.has("correction"));
        return saved;
    }

    /** Both refuse, with the same code and the same fields. */
    private ResultActions refused(Map<String, Object> request) throws Exception {
        ResultActions result = send(request);
        int status = result.andReturn().getResponse().getStatus();
        assertThat(status).isGreaterThanOrEqualTo(400);
        JsonNode problem = stock.expect(result, status);
        JsonNode preview = stock.expect(sendPreview(request), status);
        assertThat(preview.get("code")).isEqualTo(problem.get("code"));
        assertThat(preview.get("errors").values()).containsExactlyInAnyOrderElementsOf(problem.get("errors").values());
        return result;
    }

    private static String text(JsonNode entry, String field) {
        return entry.has(field) ? entry.get(field).asString() : "none";
    }

    @Test // W06.6, FM-BK-1, FM-BK-4, FM-BK-11, FM-BK-16, FM-CT-2: one transaction per booking type, details in none
    void mixedChanges_areBookedByTheirKind() throws Exception {
        JsonNode moved = entry();
        JsonNode dated = entry();
        JsonNode repacked = entry();
        JsonNode shelf = stock.location();
        JsonNode tin = stock.containerType(120);
        Map<String, Object> request = table(edit(repacked, "containerTypeId", id(tin), "note", " blue lid "),
                edit(moved, "locationId", id(shelf)), edit(dated, "dueDate", "2026-07-01"));
        request.put("note", "spring cleaning");

        JsonNode saved = save(request);

        JsonNode transfer = saved.at("/transactions/0");
        JsonNode correction = saved.at("/transactions/1");
        assertThat(saved.get("transactions")).hasSize(2);
        assertThat(transfer.get("type").asString()).isEqualTo("TRANSFER");
        assertThat(transfer.has("key")).isFalse();
        assertThat(correction.get("type").asString()).isEqualTo("INVENTORY");
        assertThat(correction.at("/key/id").asLong()).isEqualTo(reason);
        for (JsonNode booked : List.of(transfer, correction)) {
            assertThat(booked.get("note").asString()).isEqualTo("spring cleaning");
            assertThat(booked.get("occurredAt").asString()).isEqualTo(BOOKED_AT.toString());
            assertThat(booked.get("source").asString()).isEqualTo("WEB");
            assertThat(booked.get("rows")).hasSize(1);
        }
        assertThat(transfer.at("/rows/0/stockEntryId").asLong()).isEqualTo(id(moved));
        assertThat(correction.at("/rows/0/stockEntryId").asLong()).isEqualTo(id(dated));
        assertThat(decimal(correction.at("/rows/0/amount"))).isZero();
        assertThat(saved.at("/entries/0/note").asString()).isEqualTo("blue lid");
        assertThat(decimal(saved.at("/entries/0/tareWeight"))).isEqualByComparingTo("120");
        assertThat(saved.at("/entries/1/location/id").asLong()).isEqualTo(id(shelf));
        assertThat(text(saved.at("/entries/1"), "dueDate")).isEqualTo("2026-06-01");
        assertThat(text(saved.at("/entries/2"), "dueDate")).isEqualTo("2026-07-01");
        assertThat(text(saved.at("/entries/2"), "chillFrom")).as("follows, FM-CH-1").isEqualTo("2026-06-29");
    }

    @Test // W06.6, FM-CT-2, FM-S-2: no booking, by the rules of a single change
    void detailsAlone_bookNothing() throws Exception {
        JsonNode entry = entry();
        JsonNode tin = stock.containerType(300);

        JsonNode saved = save(table(edit(entry, "containerTypeId", id(tin), "tareWeight", 301, "note", null)));
        assertThat(saved.get("transactions")).isEmpty();
        JsonNode after = saved.at("/entries/0");
        assertThat(decimal(after.get("tareWeight"))).isEqualByComparingTo("301");
        assertThat(after.has("note")).isFalse();
        saved = save(table(edit(after, "containerTypeId", null)));
        assertThat(saved.at("/entries/0").has("containerType")).isFalse();
        assertThat(decimal(saved.at("/entries/0/tareWeight"))).isEqualByComparingTo("301");
        saved = save(table(edit(saved.at("/entries/0"), "tareWeight", null)));
        assertThat(saved.at("/entries/0").has("tareWeight")).isFalse();
        assertThat(save(table(edit(saved.at("/entries/0")))).at("/entries/0")).isEqualTo(saved.at("/entries/0"));
    }

    @Test // W06.6, FM-BK-12, FM-CH-1: the freezer proposes a date, the one typed wins, in the transfer itself
    void freezing_proposesUnlessADateIsTyped() throws Exception {
        long freezer = id(client.location("FREEZER"));

        JsonNode saved = save(table(edit(entry(), "locationId", freezer),
                edit(entry(), "locationId", freezer, "dueDate", "2026-12-24")));

        assertThat(saved.get("transactions")).hasSize(1);
        JsonNode proposed = saved.at("/entries/0");
        assertThat(text(proposed, "dueDate")).isEqualTo(DAY.plusDays(90).toString());
        assertThat(text(proposed, "chillFrom")).isEqualTo(DAY.plusDays(88).toString());
        assertThat(text(proposed, "frozenOn")).isEqualTo(DAY.toString());
        assertThat(text(saved.at("/entries/1"), "dueDate")).isEqualTo("2026-12-24");
        assertThat(text(saved.at("/entries/1"), "chillFrom")).isEqualTo("2026-12-22");

        Map<String, Object> asItIs = table(edit(entry(), "locationId", freezer));
        asItIs.put("useDefaults", false);
        assertThat(text(save(asItIs).at("/entries/0"), "dueDate")).isEqualTo("2026-06-01");
    }

    @Test // W06.6, FM-BK-11, FM-BK-16: what a transfer cannot say follows as a correction, with the result typed
    void transferAndCorrectionOfOneEntry_endAsTyped() throws Exception {
        long freezer = id(client.location("FREEZER"));
        JsonNode cleared = entry();
        JsonNode chilled = entry();
        JsonNode both = entry();
        JsonNode asProposed = entry();

        JsonNode saved = save(table(edit(cleared, "locationId", freezer, "dueDate", null),
                edit(chilled, "locationId", freezer, "chillFrom", "2026-04-01"),
                edit(both, "locationId", freezer, "dueDate", "2026-08-01", "chillFrom", null),
                edit(asProposed, "locationId", freezer, "chillFrom", DAY.plusDays(88).toString())));

        assertThat(saved.at("/transactions/0/rows")).hasSize(4);
        assertThat(saved.at("/transactions/1/rows")).hasSize(3);
        assertThat(saved.get("entries")).allSatisfy(after -> {
            assertThat(after.at("/location/id").asLong()).isEqualTo(freezer);
            assertThat(text(after, "frozenOn")).isEqualTo(DAY.toString());
        });
        assertThat(text(saved.at("/entries/0"), "dueDate")).isEqualTo("none");
        assertThat(text(saved.at("/entries/0"), "chillFrom")).isEqualTo("none");
        assertThat(text(saved.at("/entries/1"), "dueDate")).isEqualTo(DAY.plusDays(90).toString());
        assertThat(text(saved.at("/entries/1"), "chillFrom")).isEqualTo("2026-04-01");
        assertThat(text(saved.at("/entries/2"), "dueDate")).isEqualTo("2026-08-01");
        assertThat(text(saved.at("/entries/2"), "chillFrom")).isEqualTo("none");
    }

    @Test // W06.6, FM-BK-3, FM-CT-2: backwards one after the other; what is no booking stays
    void reversal_goesBackwards() throws Exception {
        JsonNode entry = entry();
        JsonNode other = entry();
        Map<String, JsonNode> before = client.content(id(entry));
        JsonNode tin = stock.containerType(120);
        JsonNode saved = save(table(
                edit(entry, "locationId", id(client.location("FREEZER")), "dueDate", null, "containerTypeId", id(tin)),
                edit(other, "dueDate", "2026-07-01")));
        long transfer = id(saved.at("/transactions/0"));
        long correction = id(saved.at("/transactions/1"));

        JsonNode blocked = stock.assertProblem(stock.reverse(transfer), 422, "REVERSAL_BLOCKED");
        assertThat(blocked.at("/blockedBy/0/id").asLong()).isEqualTo(correction);
        stock.expect(stock.reverse(correction), 200);
        assertThat(text(stock.entry(id(entry)), "dueDate")).isEqualTo(DAY.plusDays(90).toString());
        stock.expect(stock.reverse(transfer), 200);

        Map<String, JsonNode> after = client.content(id(entry));
        assertThat(after.remove("containerType").get("id").asLong()).isEqualTo(id(tin));
        assertThat(decimal(after.remove("tareWeight"))).isEqualByComparingTo("120");
        before.keySet().removeAll(List.of("containerType", "tareWeight"));
        assertThat(after).isEqualTo(before);
        assertThat(text(stock.entry(id(other)), "dueDate")).isEqualTo("2026-06-01");
    }

    @Test // W06.6, FM-BK-1: every violated rule at its field, by the rules of the single changes; nothing is changed
    void violations_areNamedTogether() throws Exception {
        JsonNode good = entry();
        JsonNode inactive = stock.location();
        client.deactivateLocation(inactive);
        JsonNode never = client.entry(stock.product("neverExpires", true));
        JsonNode same = entry();
        JsonNode retired = stock.containerType(1);
        stock.putMaster("/api/v1/container-types/" + id(retired), body("name", retired.get("name"), "tareWeight", 1,
                "active", false, "version", 0));
        Map<String, Object> request = table(edit(good, "note", "x"), edit(good, "note", "y"),
                body("stockEntryId", Long.MAX_VALUE, "version", 0), edit(entry(), "locationId", id(inactive)),
                edit(entry(), "locationId", Long.MAX_VALUE, "containerTypeId", id(retired)),
                edit(same, "locationId", same.at("/location/id")), edit(never, "dueDate", "2027-01-01"),
                edit(entry(), "dueDate", "2026-06-01"), edit(entry(), "chillFrom", "2026-05-20"),
                edit(never, "containerTypeId", Long.MAX_VALUE));
        request.put("correctionKeyId", Long.MAX_VALUE);
        request.put("transferKeyId", reason);
        request.put("occurredAt", "2999-01-01T00:00:00Z");

        stock.assertViolations(refused(request), "entries[1].stockEntryId:DUPLICATE",
                "entries[2].stockEntryId:UNKNOWN_ID", "entries[3].locationId:REFERENCE_INACTIVE",
                "entries[4].locationId:UNKNOWN_ID", "entries[4].containerTypeId:REFERENCE_INACTIVE",
                "entries[5].locationId:SAME_LOCATION", "entries[6].dueDate:NEVER_EXPIRES",
                "entries[7].dueDate:NOTHING_CHANGED", "entries[8].chillFrom:NOTHING_CHANGED",
                "entries[9].stockEntryId:DUPLICATE", "entries[9].containerTypeId:UNKNOWN_ID",
                "correctionKeyId:UNKNOWN_ID", "transferKeyId:UNKNOWN_ID", "occurredAt:DATE_IN_FUTURE");
        assertThat(stock.entry(id(good))).isEqualTo(good);
    }

    @Test // W06.6, FM-CT-1, API-C-3: the form of the single values comes first, whatever the entries are like
    void form_isCheckedFirst() throws Exception {
        stock.assertViolations(refused(table(body("version", 0, "stockEntryId", 1, "tareWeight", -1, "locationId",
                null, "note", "n".repeat(501)), body("stockEntryId", 1, "tareWeight", 0.00001))),
                "entries[0].tareWeight:POSITIVE_OR_ZERO", "entries[0].locationId:NOT_NULL", "entries[0].note:SIZE",
                "entries[1].version:NOT_NULL", "entries[1].tareWeight:AMOUNT");
        stock.assertViolations(refused(body("entries", List.of())), "entries:NOT_EMPTY");
        stock.assertViolations(refused(body("entries", Collections.nCopies(StockEntryBulkService.MAX_ENTRIES + 1,
                body("stockEntryId", 1, "version", 0)))), "entries:SIZE");
    }

    @Test // W06.6, FM-S-2, API-C-6: used up before changed, changed before everything else, each at its entry
    void closedAndStaleEntries_areReportedInTurn() throws Exception {
        JsonNode good = entry();
        JsonNode stale = entry();
        stock.expect(stock.patchJson(ENTRIES + "/" + id(stale), body("version", stale.get("version"), "note", "new"),
                stock.user()), 200);
        JsonNode bought = stock.purchase("productId", id(product), "amount", 1, "unit", "g");
        stock.expect(stock.reverse(id(bought.get("transaction"))), 200);
        Map<String, Object> wrong = edit(good, "locationId", Long.MAX_VALUE);

        JsonNode closed = stock.assertProblem(refused(table(wrong, edit(stale, "note", "x"),
                edit(bought.at("/entries/0"), "note", "x"))), 422, "STOCK_ENTRY_CLOSED");
        assertThat(closed.get("errors")).hasSize(1);
        assertThat(closed.at("/errors/0/field").asString()).isEqualTo("entries[2].stockEntryId");
        JsonNode changed = stock.assertProblem(refused(table(wrong, edit(stale, "note", "x"))), 409,
                "CONCURRENT_MODIFICATION");
        assertThat(changed.get("errors")).hasSize(1);
        assertThat(changed.at("/errors/0/field").asString()).isEqualTo("entries[1].version");
        assertThat(stock.entry(id(stale)).get("note").asString()).isEqualTo("new");
    }

    @Test // W06.6, FM-BK-12, FM-BK-4: the preview shows what is missing, the request is refused without it
    void confirmationAndKey_areShownByThePreview() throws Exception {
        JsonNode entry = client.entry(stock.product("freezable", false));
        Map<String, Object> edit = edit(entry, "locationId", id(client.location("FREEZER")), "chillFrom",
                "2026-04-01");
        Map<String, Object> request = body("entries", List.of(edit));

        JsonNode preview = stock.expect(sendPreview(request), 200).get("preview");
        assertThat(preview.at("/entries/0/notFreezable").asBoolean()).isTrue();
        assertThat(preview.at("/entries/0/freezing").asBoolean()).isTrue();
        assertThat(preview.at("/entries/0/thawing").asBoolean()).isFalse();
        assertThat(preview.at("/entries/0/transferred").asBoolean()).isTrue();
        assertThat(preview.at("/entries/0/corrected").asBoolean()).isTrue();
        assertThat(preview.at("/entries/0/locationFrom")).isEqualTo(entry.get("location"));
        assertThat(preview.at("/transfer/keyRequired").asBoolean()).isFalse();
        assertThat(preview.at("/correction/keyRequired").asBoolean()).isTrue();
        stock.assertViolations(send(request), "entries[0].confirmNotFreezable:NOT_FREEZABLE",
                "correctionKeyId:REQUIRED");
        assertThat(stock.entry(id(entry))).isEqualTo(entry);

        edit.put("confirmNotFreezable", true);
        request.put("correctionKeyId", reason);
        assertThat(save(request).get("transactions")).hasSize(2);
    }

    @Test // W06.6, FM-BK-4: a key for a booking that does not take place is not looked at
    void keyWithoutBooking_isIgnored() throws Exception {
        Map<String, Object> request = table(edit(entry(), "note", "x"));
        request.put("correctionKeyId", Long.MAX_VALUE);
        request.put("transferKeyId", Long.MAX_VALUE);

        assertThat(save(request).get("transactions")).isEmpty();
    }

    @Test // FM-BK-6, W06.6: the same request changes once; a request that differs in any value is another one
    void repetition_changesOnce() throws Exception {
        JsonNode entry = entry();
        Map<String, Object> request = table(edit(entry, "dueDate", "2026-07-01", "note", "first"));
        String key = newKey();

        String first = stock.patchWithKey(ENTRIES, request, key, stock.user()).andReturn().getResponse()
                .getContentAsString();
        ResultActions repeated = stock.patchWithKey(ENTRIES, request, key, stock.user());

        stock.expect(repeated, 200);
        assertThat(repeated.andReturn().getResponse().getContentAsString()).isEqualTo(first);
        assertThat(stock.expect(stock.getAs(TRANSACTIONS + "?productId=" + id(product), stock.user()), 200)
                .get("content")).as("purchase and correction").hasSize(2);
        for (Map<String, Object> other : List.of(edit(entry, "dueDate", "2026-07-02", "note", "first"),
                edit(entry, "dueDate", null, "note", "first"), edit(entry, "note", "first"))) {
            stock.assertProblem(stock.patchWithKey(ENTRIES, table(other), key, stock.user()), 409,
                    "IDEMPOTENCY_KEY_REUSED");
        }
        stock.assertViolations(stock.patchWithKey(ENTRIES, request, null, stock.user()), "Idempotency-Key:REQUIRED");
    }

    @Test // W06.6, Q-SEC-5
    void reader_changesNothing() throws Exception {
        Map<String, Object> request = table(edit(entry(), "note", "x"));

        stock.assertProblem(stock.patchWithKey(ENTRIES, request, newKey(), stock.userWith(Permission.STOCK_READ)),
                403, "FORBIDDEN");
    }
}
