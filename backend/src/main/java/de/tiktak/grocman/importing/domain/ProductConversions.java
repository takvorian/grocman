package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.ConversionFilter;
import de.tiktak.grocman.masterdata.domain.ConversionScope;
import de.tiktak.grocman.masterdata.domain.ConversionView;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.UnitConversionService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * FM-IMP-3, {@code quantity_unit_conversions} of products: by the same rules as the global ones ({@link ConversionPlan}),
 * for each product that follows Grocy. The conversions of all others stay as they are.
 */
final class ProductConversions {

    private static final ImportEntity ENTITY = ImportEntity.PRODUCT_CONVERSION;

    private final UnitConversionService service;
    private final StageContext context;
    private final ImportedBasics basics;
    private final ProductPlan products;
    private final KnownOrigins known;
    /** Of every product, by its number in GrocMan. */
    private final Map<Long, List<ConversionView>> stored;
    private final Map<ProductTarget, ConversionPlan> plans = new HashMap<>();
    private final List<PlannedChange> ofStoredProducts = new ArrayList<>();
    private final List<PlannedChange> ofNewProducts = new ArrayList<>();
    private final List<ProductTarget> changedProducts = new ArrayList<>();

    ProductConversions(UnitConversionService service, ImportMappings mappings, StageContext context,
            ProductPlan products) {
        this.service = service;
        this.context = context;
        this.basics = context.handover().basics();
        this.products = products;
        this.known = mappings.of(ImportSource.GROCY, ENTITY);
        this.stored = MasterRecords
                .all(page -> service.list(new ConversionFilter(null, ConversionScope.PRODUCT, null, null), page))
                .stream().collect(Collectors.groupingBy(
                        view -> Objects.requireNonNull(view.product(), "of a product").id()));
    }

    /** To be carried out before the products. */
    List<PlannedChange> ofStoredProducts() {
        return ofStoredProducts;
    }

    /** To be carried out after the products. */
    List<PlannedChange> ofNewProducts() {
        return ofNewProducts;
    }

    /** Products GrocMan has whose conversions change. */
    List<ProductTarget> changedProducts() {
        return changedProducts;
    }

    /** @param rows by the numbers of the products in Grocy */
    void plan(Map<Long, List<GrocyConversion>> rows) {
        rows.forEach(this::planProduct);
        sayGone(rows);
        products.targets().stream().filter(ProductTarget::follows).forEach(this::sayWithoutWay);
    }

    private void planProduct(long grocyId, List<GrocyConversion> rows) {
        ProductTarget target = products.target(grocyId);
        if (target == null || target.treatment() == ProductTarget.Treatment.LEFT_OUT) {
            planNothing(rows, Outcome.SKIPPED);
            context.report().say(SourceRef.of(ENTITY, rows.getFirst().id(), target == null ? Long.toString(grocyId)
                    : target.record().name()), ImportMessageCode.CONVERSIONS_WITHOUT_PRODUCT,
                    ImportArgument.number(grocyId));
        } else if (target.follows()) {
            planFollowing(target, rows);
        } else {
            planNothing(rows, target.treatment() == ProductTarget.Treatment.RECOGNISED ? Outcome.UNCHANGED
                    : Outcome.SKIPPED);
        }
    }

    private void planNothing(List<GrocyConversion> rows, Outcome outcome) {
        int pairs = ConversionPlan.pairs(rows, basics.units()).size();
        context.report().read(ENTITY, pairs);
        for (int pair = 0; pair < pairs; pair++) {
            ofStoredProducts.add(PlannedChange.none(ENTITY, outcome));
        }
    }

    private void planFollowing(ProductTarget target, List<GrocyConversion> rows) {
        ConversionPlan plan = new ConversionPlan(new ConversionPlan.Owner(ENTITY, target.record(), target::isSaved,
                draft -> service.createForProduct(target.id(), draft), basics.conversions().after()), service, known,
                basics.units(), storedOf(target.id()), context);
        plans.put(target, plan);
        List<PlannedChange> changes = plan.plan(rows);
        if (target.stored() == null) {
            ofNewProducts.addAll(changes);
            return;
        }
        ofStoredProducts.addAll(changes);
        if (changes.stream().map(PlannedChange::outcome)
                .anyMatch(outcome -> outcome == Outcome.CREATED || outcome == Outcome.UPDATED)) {
            changedProducts.add(target);
        }
    }

    private List<ConversionView> storedOf(long productId) {
        return stored.getOrDefault(productId, List.of());
    }

    private void sayGone(Map<Long, List<GrocyConversion>> rows) {
        Set<String> numbers = rows.values().stream().flatMap(List::stream).map(row -> Long.toString(row.id()))
                .collect(Collectors.toSet());
        Set<Long> met = plans.values().stream().flatMap(plan -> plan.met().stream()).collect(Collectors.toSet());
        long gone = known.goneInSource(numbers::contains, stored.values().stream().flatMap(List::stream)
                .map(ConversionView::id).filter(id -> !met.contains(id)).collect(Collectors.toSet()));
        if (gone > 0) {
            context.report().say(ENTITY, ImportMessageCode.GONE_IN_SOURCE, ImportArgument.number(gone));
        }
    }

    // --- FM-U-3: from the purchase unit to the stock unit -----------------------------------------------------------

    /** Grocy 4.7.1 copies products without some of their conversions. */
    private void sayWithoutWay(ProductTarget target) {
        ProductLinks links = products.draft(target).links();
        Long purchase = links.purchaseUnitId();
        long stock = Objects.requireNonNull(links.stockUnitId(), "required");
        if (purchase == null || purchase == stock) {
            return;
        }
        if (!hasWay(target, links, purchase, stock)) {
            context.report().say(target.ref(), ImportMessageCode.NO_WAY_FROM_PURCHASE_UNIT,
                    ImportArgument.text(basics.units().nameOf(purchase)),
                    ImportArgument.text(basics.units().nameOf(stock)));
        }
    }

    /** Whether conversions lead from one unit to another for a product, those this import only plans included. */
    boolean hasWay(ProductTarget target, long from, long to) {
        ProductDraft draft = target.follows() ? products.draft(target) : target.current();
        return draft != null && hasWay(target, draft.links(), from, to);
    }

    private boolean hasWay(ProductTarget target, ProductLinks links, long from, long to) {
        return isConnected(from, to, Stream.of(conversionsOf(target.id(), target),
                conversionsOfParent(links.parentProductId()), basics.conversions().after()).flatMap(List::stream)
                .toList());
    }

    private List<ConversionPlan.Conversion> conversionsOfParent(@Nullable Long parentId) {
        return parentId == null ? List.of() : conversionsOf(parentId, products.withId(parentId));
    }

    private List<ConversionPlan.Conversion> conversionsOf(long productId, @Nullable ProductTarget target) {
        ConversionPlan plan = target == null ? null : plans.get(target);
        return plan == null ? storedOf(productId).stream().map(ConversionPlan.Conversion::of).toList() : plan.after();
    }

    private static boolean isConnected(long from, long to, List<ConversionPlan.Conversion> conversions) {
        Set<Long> reached = new HashSet<>(Set.of(from));
        boolean further = true;
        while (further) {
            further = false;
            for (ConversionPlan.Conversion conversion : conversions) {
                if (reached.contains(conversion.from()) != reached.contains(conversion.to())) {
                    reached.add(conversion.from());
                    reached.add(conversion.to());
                    further = true;
                }
            }
        }
        return reached.contains(to);
    }
}
