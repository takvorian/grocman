package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.domain.StoredProduct;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * FM-IMP-1: which product of GrocMan each product of Grocy is. First the one it became before, then one of the same
 * name, else a new one. Unlike units or stores two products never share one: each has a stock of its own. The product
 * of a row Grocy still has is therefore not free, also while that row cannot be taken over. The product of a row that
 * is gone is: it stays the import's, and a new row of its name is its counterpart now ({@link KnownOrigins}).
 */
final class ProductAssignment {

    private final Map<Long, StoredProduct> stored;
    private final Map<Long, ProductTarget> byGrocyId = new TreeMap<>();
    private final Map<Long, ProductTarget> byId = new HashMap<>();
    /** What rows that are left out became before, by their numbers in Grocy. */
    private final Map<Long, StoredProduct> ofLeftOutRows = new HashMap<>();

    ProductAssignment(GrocyRecord.Table table, Collection<StoredProduct> products, KnownOrigins known,
            StageContext context) {
        ImportBehaviour behaviour = context.behaviour();
        stored = products.stream().collect(Collectors.toMap(StoredProduct::id, Function.identity()));
        Map<String, StoredProduct> byName = products.stream().collect(Collectors.toMap(
                product -> UniqueNames.comparisonKey(product.draft().name()), Function.identity()));
        Set<Long> readable = table.records().stream().map(record -> record.row().id()).collect(Collectors.toSet());
        for (GrocyRow row : table.rows()) {
            StoredProduct product = readable.contains(row.id()) ? null
                    : productOf(SourceRef.of(ImportEntity.PRODUCT, row.id(), ""), known);
            if (product != null) {
                ofLeftOutRows.put(row.id(), product);
            }
        }
        Set<Long> taken = ofLeftOutRows.values().stream().map(StoredProduct::id)
                .collect(Collectors.toCollection(HashSet::new));
        List<GrocyRecord> others = new ArrayList<>();
        for (GrocyRecord record : table.records()) {
            StoredProduct product = productOf(record.ref(), known);
            if (product != null && taken.add(product.id())) {
                assign(record, product, known, behaviour);
            } else {
                others.add(record);
            }
        }
        for (GrocyRecord record : others) {
            StoredProduct sameName = byName.get(record.key());
            boolean free = sameName != null && taken.add(sameName.id());
            assign(record, free ? sameName : null, known, behaviour);
            if (free) {
                sayRowGone(record, sameName, known, context.report());
            }
        }
    }

    /** Once: from now on the product is known as that of the new row. */
    private static void sayRowGone(GrocyRecord record, StoredProduct product, KnownOrigins known,
            StageReport report) {
        String gone = known.latestOf(product.id());
        if (gone != null) {
            report.say(record.ref(), ImportMessageCode.PRODUCT_OF_GONE_ROW, ImportArgument.text(gone),
                    ImportArgument.text(record.ref().externalId()));
        }
    }

    private @Nullable StoredProduct productOf(SourceRef record, KnownOrigins known) {
        ImportMapping mapping = known.of(record);
        return mapping == null ? null : stored.get(mapping.getInternalId());
    }

    /** The product a row became that Grocy still has but that cannot be taken over this time. */
    @Nullable StoredProduct ofLeftOutRow(long grocyId) {
        return ofLeftOutRows.get(grocyId);
    }

    private void assign(GrocyRecord record, @Nullable StoredProduct product, KnownOrigins known,
            ImportBehaviour behaviour) {
        ProductTarget.Treatment treatment = product == null ? ProductTarget.Treatment.FOLLOWS
                : !known.isCreatedByImport(product.id()) ? ProductTarget.Treatment.RECOGNISED
                : behaviour == ImportBehaviour.SKIP ? ProductTarget.Treatment.LEFT_ALONE
                : ProductTarget.Treatment.FOLLOWS;
        ProductTarget target = new ProductTarget(record, product, treatment);
        byGrocyId.put(record.row().id(), target);
        byId.put(target.id(), target);
    }

    /** By their numbers in Grocy. */
    List<ProductTarget> targets() {
        return List.copyOf(byGrocyId.values());
    }

    /** @param id as it was before anything was saved: {@link ProductTarget#id} */
    @Nullable ProductTarget withId(long id) {
        return byId.get(id);
    }

    @Nullable ProductTarget target(long grocyId) {
        return byGrocyId.get(grocyId);
    }

    /** Every product GrocMan has, by its number. */
    Map<Long, StoredProduct> stored() {
        return stored;
    }

    /** Those that are not changed, whether Grocy has them or not. */
    List<StoredProduct> unchangedProducts() {
        Set<Long> following = byGrocyId.values().stream().filter(ProductTarget::follows).map(ProductTarget::stored)
                .filter(product -> product != null).map(StoredProduct::id).collect(Collectors.toSet());
        return stored.values().stream().filter(product -> !following.contains(product.id())).toList();
    }
}
