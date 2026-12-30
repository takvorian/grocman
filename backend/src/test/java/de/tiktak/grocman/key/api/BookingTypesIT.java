package de.tiktak.grocman.key.api;

import static de.tiktak.grocman.key.api.KeyApi.BOOKING_TYPES;
import static de.tiktak.grocman.key.api.KeyApi.KEY_TYPES;
import static de.tiktak.grocman.key.api.KeyApi.WRITER;
import static de.tiktak.grocman.key.api.KeyApi.key;
import static de.tiktak.grocman.key.api.KeyApi.keyType;
import static de.tiktak.grocman.key.api.KeyApi.keysOf;
import static de.tiktak.grocman.key.api.KeyApi.unique;
import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.domain.BookingTypeService;
import de.tiktak.grocman.key.domain.BookingTypeSetup;
import de.tiktak.grocman.key.domain.TestKeyUsageCounter;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code GET /booking-types} (FM-BK-4, API-BASE, W22.3): per booking type its key type, "required" and the active keys
 * in order with the default marked. Never changes shipped data; a test that needs a free booking type takes
 * {@code PRODUCE} and releases it again.
 */
@IntegrationTest
@Import(TestKeyUsageCounter.class)
class BookingTypesIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Autowired
    private BookingTypeService bookingTypes;

    private KeyApi api;

    @BeforeEach
    void setUp() {
        api = new KeyApi(mvc, json);
    }

    @Test // FM-BK-4, FM-K-2: every booking type in declaration order with the shipped assignment
    void everyBookingType_withItsShippedKeyType() throws Exception {
        List<JsonNode> content = content(api.getJson(BOOKING_TYPES));

        assertThat(content).extracting(node -> node.get("bookingType").asString())
                .containsExactlyElementsOf(Arrays.stream(BookingType.values()).map(Enum::name).toList());
        JsonNode spoil = content.get(BookingType.SPOIL.ordinal());
        assertThat(spoil.get("keyType").get("name").asString()).isEqualTo("Spoilage reason");
        assertThat(spoil.get("required").asBoolean()).isTrue();
        assertThat(spoil.get("keys")).extracting(node -> node.get("name").asString())
                .containsExactly("Expired", "Mould", "Dropped", "Tastes bad", "Other");
        assertThat(spoil.get("keys")).allSatisfy(node -> {
            assertThat(node.get("isDefault").asBoolean()).isFalse();
            assertThat(node.get("color").asString()).matches("#[0-9A-F]{6}");
        });
        for (BookingType moving : List.of(BookingType.TRANSFER, BookingType.SPLIT, BookingType.MERGE,
                BookingType.OPEN)) {
            JsonNode entry = content.get(moving.ordinal());
            assertThat(entry.get("keyType").get("name").asString()).as(moving.name()).isEqualTo("Transfer reason");
            assertThat(entry.get("required").asBoolean()).isFalse();
            assertThat(entry.get("keys")).isEmpty();
        }
        assertThat(content.get(BookingType.INVENTORY.ordinal()).get("required").asBoolean()).isTrue();
        assertThat(content.get(BookingType.PURCHASE.ordinal()).get("required").asBoolean()).isFalse();
        assertThat(content.get(BookingType.REVERSAL.ordinal()).get("keyType").get("name").asString())
                .isEqualTo("Reversal reason");
    }

    @Test // W22.3: a booking type without key type is free: no key type, not required, no keys
    void freeBookingType_hasNoKeyType() throws Exception {
        JsonNode produce = content(api.getJson(BOOKING_TYPES)).get(BookingType.PRODUCE.ordinal());

        assertThat(produce.has("keyType")).as("absent, not null").isFalse();
        assertThat(produce.get("required").asBoolean()).isFalse();
        assertThat(produce.get("keys")).isEmpty();
        BookingTypeSetup setup = bookingTypes.setup(BookingType.PRODUCE);
        assertThat(setup.keyType()).isNull();
        assertThat(setup.defaultKey()).isEmpty();
    }

    @Test // FM-BK-4, FM-K-3: only active keys, in their order, the default marked
    void ownKeyType_offersActiveKeysInOrderWithTheDefault() throws Exception {
        String name = unique("Cooking result");
        JsonNode type = api.createKeyType(keyType(name, "BOOKING", false, "PRODUCE"));
        long typeId = type.get("id").asLong();
        try {
            JsonNode second = api.createKey(typeId, key("Second", "#00AA00", true, true));
            JsonNode retired = api.createKey(typeId, key("Retired", "#AA0000", false, false));
            JsonNode first = api.createKey(typeId, key("First", "#0000AA", false, true));
            api.putJson(keysOf(typeId) + "/order", java.util.Map.of("keys", List.of(
                    java.util.Map.of("id", first.get("id").asLong(), "version", 0),
                    java.util.Map.of("id", second.get("id").asLong(), "version", 0),
                    java.util.Map.of("id", retired.get("id").asLong(), "version", 0))), WRITER);
            api.putJson(KEY_TYPES + "/" + typeId, KeyApi.update(keyType(name, "BOOKING", true, "PRODUCE"), 0),
                    WRITER);

            JsonNode produce = content(api.getJson(BOOKING_TYPES)).get(BookingType.PRODUCE.ordinal());

            assertThat(produce.get("keyType").get("id").asLong()).isEqualTo(typeId);
            assertThat(produce.get("required").asBoolean()).isTrue();
            assertThat(produce.get("keys")).extracting(node -> node.get("name").asString())
                    .containsExactly("First", "Second");
            assertThat(produce.get("keys")).extracting(node -> node.get("isDefault").asBoolean())
                    .containsExactly(false, true);
            assertThat(bookingTypes.setup(BookingType.PRODUCE).defaultKey()).hasValueSatisfying(
                    choice -> assertThat(choice.id()).isEqualTo(second.get("id").asLong()));
        } finally {
            api.deleteKeyType(typeId);
        }
        assertThat(api.getJson(KEY_TYPES + "?usage=BOOKING&size=500").get("content"))
                .noneMatch(node -> node.get("id").asLong() == typeId);
    }

    @Test // FM-K, FM-P-6, D74: a shipped key says which one it is, whatever it is called; the own ones say nothing
    void shippedKeys_areNamed() throws Exception {
        List<JsonNode> content = content(api.getJson(BOOKING_TYPES));

        assertThat(content.get(BookingType.SPOIL.ordinal()).get("keys"))
                .extracting(node -> node.get("shippedKey").asString())
                .startsWith("SPOILAGE_REASON_EXPIRED", "SPOILAGE_REASON_MOULD");
        JsonNode type = api.createKeyType(keyType(unique("Cooking result"), "BOOKING", false, "PRODUCE"));
        long typeId = type.get("id").asLong();
        try {
            api.createKey(typeId, key("Own", "#00AA00", true, true));
            JsonNode own = content(api.getJson(BOOKING_TYPES)).get(BookingType.PRODUCE.ordinal()).at("/keys/0");
            assertThat(own.get("name").asString()).isEqualTo("Own");
            assertThat(own.has("shippedKey")).as("absent, not null").isFalse();
        } finally {
            api.deleteKeyType(typeId);
        }
    }

    @Test // FM-P-6, W05.4: which key the initial stock of a new product gets without a choice, and that it still can
    void initialStockKey_isThatOfItsTwoBookingTypes() throws Exception {
        List<JsonNode> content = content(api.getJson(BOOKING_TYPES));

        for (BookingType type : BookingType.values()) {
            JsonNode found = content.get(type.ordinal());
            if (type != BookingType.INVENTORY && type != BookingType.PURCHASE) {
                assertThat(found.has("initialStockKey")).as(type.name()).isFalse();
                continue;
            }
            JsonNode key = found.get("initialStockKey");
            assertThat(key.get("shippedKey").asString()).isEqualTo(type == BookingType.PURCHASE
                    ? "PURCHASE_KIND_INITIAL_STOCK" : "INVENTORY_REASON_INITIAL_STOCK");
            assertThat(key.get("state").asString()).isEqualTo("OFFERED");
            assertThat(found.get("keys")).anySatisfy(offered -> {
                assertThat(offered.get("id")).isEqualTo(key.at("/key/id"));
                assertThat(offered.get("shippedKey")).isEqualTo(key.get("shippedKey"));
            });
        }
    }

    private static List<JsonNode> content(JsonNode page) {
        List<JsonNode> result = new ArrayList<>();
        page.get("content").forEach(result::add);
        return result;
    }
}
