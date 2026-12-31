package de.tiktak.grocman.importing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.StoredProduct;
import de.tiktak.grocman.stock.domain.EntryContent;
import de.tiktak.grocman.testsupport.TestUsers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.JsonNode;

/**
 * A Grocy can send every number as a text, its ids included (depending on PHP and its driver of the database): such a
 * text is that number, in every stage (FM-IMP-3).
 */
class GrocyImportTextNumbersIT extends ImportTestBase {

    /** What became of an import: the same for the same household, however its numbers are sent. */
    private record Household(List<String> preview, List<String> stages, List<String> messages, List<String> records) {
    }

    private static @Nullable String name(Map<Long, String> names, @Nullable Long id) {
        return id == null ? null : names.get(id);
    }

    /** Numbers of records differ from import to import, so records are named instead. */
    private String text(StoredProduct product, Map<Long, String> products, Map<Long, String> unitNames) {
        ProductDraft draft = product.draft();
        ProductLinks links = draft.links();
        Map<Long, String> places = new HashMap<>();
        allLocations().forEach(view -> places.put(view.id(), view.name()));
        Map<Long, String> storeNames = new HashMap<>();
        allStores().forEach(view -> storeNames.put(view.id(), view.name()));
        Map<Long, String> groupNames = new HashMap<>();
        allGroups().forEach(view -> groupNames.put(view.id(), view.name()));
        List<@Nullable String> linked = new ArrayList<>();
        linked.add(name(groupNames, links.productGroupId()));
        linked.add(name(products, links.parentProductId()));
        linked.add(name(unitNames, links.stockUnitId()));
        linked.add(name(unitNames, links.purchaseUnitId()));
        linked.add(name(unitNames, links.consumeUnitId()));
        linked.add(name(places, links.defaultLocationId()));
        linked.add(name(places, links.consumeLocationId()));
        linked.add(name(storeNames, links.defaultStoreId()));
        return withLinks(draft, new ProductLinks(null, null, null, null, null, null, null, null, null)) + " " + linked
                + " picture " + (productService.get(product.id()).pictureFileId() != null);
    }

    private List<String> records(ImportStageKey stage) {
        Map<Long, String> products = new HashMap<>();
        storedProducts().forEach(product -> products.put(product.id(), product.draft().name()));
        Map<Long, String> unitNames = new HashMap<>();
        allUnits().forEach(view -> unitNames.put(view.id(), view.name()));
        Stream<String> records = switch (stage) {
            case BASIC_MASTER_DATA -> Stream.of(allUnits().stream().map(ImportTestBase::draft),
                    allConversions().stream().map(view -> view.fromUnit().name() + view.factor().toPlainString()
                            + view.toUnit().name()),
                    allLocations().stream().map(view -> view.name() + view.type() + view.active()),
                    allStores().stream().map(view -> view.name() + view.active()),
                    allGroups().stream().map(view -> view.name() + view.active()))
                    .flatMap(all -> all.map(Object::toString));
            case PRODUCTS, PICTURES -> storedProducts().stream().map(product -> text(product, products, unitNames));
            case BARCODES -> read(barcodeSync::findAll).stream().map(barcode -> products.get(barcode.productId()) + " "
                    + barcode.draft().barcode() + " " + barcode.draft().amount() + " "
                    + name(unitNames, barcode.draft().unitId()) + " " + barcode.draft().note());
            case STOCK -> stockEntries.findAll().stream().map(entry -> {
                EntryContent content = entry.getContent();
                return Stream.of(entry.getExternalRef(), content.amount(), content.dueDate(), content.opened(),
                        content.openedOn(), content.purchasedOn(), content.pricePerUnit(), entry.getNote())
                        .map(Objects::toString).toList().toString();
            });
        };
        return records.sorted().toList();
    }

    private JsonNode everyMessage(JsonNode run) throws Exception {
        JsonNode page = read(mvc.perform(get(RUNS + "/" + run.path("id").asLong() + "/messages?size=200")
                .with(TestUsers.as(admin))).andExpect(status().isOk()));
        assertThat(page.path("content")).hasSize(page.path("totalElements").asInt());
        return page.path("content");
    }

    /** With an answer to every question of the household. */
    private Household household(ImportStageKey stage) throws Exception {
        scope = List.of(ImportScope.values());
        JsonNode preview = preview(ImportBehaviour.UPDATE);
        Map<String, String> answers = answersOf(preview);
        answers.put("PRODUCT_CONVERSION:9:CONVERSION_OF_ONE", "TAKE");
        JsonNode run = imported(ImportBehaviour.UPDATE, answers);
        assertThat(run.path("status").asString()).startsWith("COMPLETED");
        return new Household(Stream.of("stages", "questions", "hints").map(part -> preview.path(part).toString())
                .toList(), run.path("stages").valueStream()
                        .filter(done -> done.path("stage").asString().equals(stage.name()))
                        .map(done -> done.path("counts").toString()).toList(),
                everyMessage(run).valueStream().map(message -> Stream.of("entity", "externalId",
                        "recordName", "text").map(part -> message.path(part).asString("-")).toList().toString())
                        .toList(), records(stage));
    }

    @ParameterizedTest // FM-IMP-1, FM-IMP-3: records, counts and messages are the same, and so is the second import
    @EnumSource(ImportStageKey.class)
    void numbersSentAsText_areTheseNumbers(ImportStageKey stage) throws Exception {
        Household numbers = household(stage);
        assertThat(numbers.stages()).singleElement().asString().isNotEqualTo("[]");
        assertThat(numbers.records()).isNotEmpty();
        onlyShippedRecords();
        grocy.sendsNumbersAsText();
        assertThat(grocy.row(PRODUCTS, 1).path("id").isString()).isTrue();

        assertThat(household(stage)).isEqualTo(numbers);

        JsonNode again = imported(ImportBehaviour.UPDATE, Map.of());
        assertThat(again.path("stages").valueStream().flatMap(done -> done.path("counts").valueStream())
                .map(count -> count.path("created").asInt() + count.path("updated").asInt()).toList())
                .as("the second import").allMatch(changed -> changed == 0);
    }
}
