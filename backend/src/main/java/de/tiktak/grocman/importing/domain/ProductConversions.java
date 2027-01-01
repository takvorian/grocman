package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.CandidateConversion;
import de.tiktak.grocman.masterdata.domain.ConversionDraft;
import de.tiktak.grocman.masterdata.domain.ConversionFilter;
import de.tiktak.grocman.masterdata.domain.ConversionOutcome;
import de.tiktak.grocman.masterdata.domain.ConversionQuery;
import de.tiktak.grocman.masterdata.domain.ConversionScope;
import de.tiktak.grocman.masterdata.domain.ConversionView;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.ResolutionLevel;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import de.tiktak.grocman.masterdata.domain.UnitConversionService;
import de.tiktak.grocman.masterdata.domain.UnitDraft;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * FM-IMP-3, {@code quantity_unit_conversions} of products: by the same rules as the global ones
 * ({@link ConversionPlan}), for each product that follows Grocy. The conversions of all others stay as they are.
 */
final class ProductConversions {

    private static final ImportEntity ENTITY = ImportEntity.PRODUCT_CONVERSION;

    private final StageContext context;
    private final ImportedBasics basics;
    private final ProductPlan products;
    private final KnownOrigins known;
    /** Of every product, by its number in GrocMan. */
    private final Map<Long, List<ConversionView>> stored;
    private final Map<ProductTarget, ConversionPlan> plans = new HashMap<>();
    /** Whether a unit has a size of its own, by its number in GrocMan. */
    private final Map<Long, Boolean> measures = new HashMap<>();
    private final List<PlannedChange> changes = new ArrayList<>();
    private final List<PlannedConversion> toSave = new ArrayList<>();

    ProductConversions(UnitConversionService service, ImportMappings mappings, StageContext context,
            ProductPlan products) {
        this.context = context;
        this.basics = context.handover().basics();
        this.products = products;
        this.known = mappings.of(ImportSource.GROCY, ENTITY);
        this.stored = MasterRecords
                .all(page -> service.list(new ConversionFilter(null, ConversionScope.PRODUCT, null, null), page))
                .stream().collect(Collectors.groupingBy(
                        view -> Objects.requireNonNull(view.product(), "of a product").id()));
    }

    /** To be carried out once {@link #toSave} has been saved. */
    List<PlannedChange> changes() {
        return changes;
    }

    /** Conversions that are created or changed. */
    List<PlannedConversion> toSave() {
        return toSave;
    }

    /** @param rows by the numbers of the products in Grocy */
    void plan(Map<Long, List<GrocyConversion>> rows) {
        rows.forEach(this::planProduct);
        sayGone(rows);
    }

    private void planProduct(long grocyId, List<GrocyConversion> rows) {
        ProductTarget target = products.target(grocyId);
        if (target == null || target.treatment() == ProductTarget.Treatment.LEFT_OUT) {
            planNothing(rows, Outcome.SKIPPED);
            sayWithoutProduct(grocyId, target, rows);
        } else if (target.follows()) {
            planFollowing(target, rows);
        } else {
            planNothing(rows, target.treatment() == ProductTarget.Treatment.RECOGNISED ? Outcome.UNCHANGED
                    : Outcome.SKIPPED);
        }
    }

    /** Nobody knows whose those are whose product cannot be read. */
    private void sayWithoutProduct(long grocyId, @Nullable ProductTarget target, List<GrocyConversion> rows) {
        List<GrocyConversion> others = new ArrayList<>();
        for (GrocyConversion row : rows) {
            GrocyConversion.Unreadable unreadable = row.unreadable();
            if (grocyId == 0 && unreadable != null) {
                context.report().sayLeftOut(SourceRef.of(ENTITY, row.id(), Long.toString(row.id())),
                        unreadable.column(), unreadable.sent());
            } else {
                others.add(row);
            }
        }
        if (!others.isEmpty()) {
            context.report().say(SourceRef.of(ENTITY, others.getFirst().id(), target == null ? Long.toString(grocyId)
                    : target.record().name()), ImportMessageCode.CONVERSIONS_WITHOUT_PRODUCT,
                    ImportArgument.number(grocyId));
        }
    }

    private void planNothing(List<GrocyConversion> rows, Outcome outcome) {
        int pairs = ConversionPlan.pairs(rows, basics.units()).size();
        context.report().read(ENTITY, pairs);
        for (int pair = 0; pair < pairs; pair++) {
            changes.add(PlannedChange.none(ENTITY, outcome));
        }
    }

    private void planFollowing(ProductTarget target, List<GrocyConversion> rows) {
        ConversionPlan plan = new ConversionPlan(new ConversionPlan.Owner(ENTITY, target.record(),
                draft -> save(target, null, draft.get()),
                (replaced, draft) -> save(target, replaced, draft.get()),
                basics.conversions().after()), known, basics.units(), storedOf(target.id()), context);
        plans.put(target, plan);
        changes.addAll(plan.plan(rows));
    }

    private Supplier<@Nullable Long> save(ProductTarget target, @Nullable ConversionView replaced,
            ConversionDraft draft) {
        PlannedConversion planned = new PlannedConversion(target, replaced, draft);
        toSave.add(planned);
        return planned::id;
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

    // --- FM-U-3: what counts after the import -----------------------------------------------------------------------

    /** Grocy 4.7.1 copies products without some of their conversions. To be asked once the products are planned. */
    void sayWithoutWay() {
        products.targets().stream().filter(ProductTarget::follows).forEach(this::sayWithoutWay);
    }

    private void sayWithoutWay(ProductTarget target) {
        ProductLinks links = products.draft(target).links();
        Long purchase = links.purchaseUnitId();
        long stock = Objects.requireNonNull(links.stockUnitId(), "required");
        if (purchase == null || purchase == stock) {
            return;
        }
        if (converted(new ConversionQuery(BigDecimal.ONE, purchase, stock), target, links.parentProductId())
                instanceof ConversionOutcome.NoPath) {
            context.report().say(target.ref(), ImportMessageCode.NO_WAY_FROM_PURCHASE_UNIT,
                    ImportArgument.text(basics.units().nameOf(purchase)),
                    ImportArgument.text(basics.units().nameOf(stock)));
        }
    }

    /**
     * An amount of a product, converted with what counts for it after the import: its own
     * conversions, those of its parent and the global ones (FM-U-3). After {@link #plan}.
     */
    ConversionOutcome converted(ConversionQuery query, ProductTarget target, @Nullable Long parentId) {
        return UnitConversionResolver.resolvePlanned(query,
                candidates(target, parentId, parentId == null ? null : products.withId(parentId)));
    }

    /**
     * What counts for amounts of a product after the import.
     *
     * @param parent the parent as a product of Grocy, {@code null} for one that none is
     */
    List<CandidateConversion> candidates(ProductTarget target, @Nullable Long parentId,
            @Nullable ProductTarget parent) {
        return Stream.of(candidates(conversionsOf(target.id(), target), ResolutionLevel.PRODUCT),
                candidates(parentId == null ? List.of() : conversionsOf(parentId, parent),
                        ResolutionLevel.PARENT_PRODUCT),
                candidates(basics.conversions().after(), ResolutionLevel.GLOBAL)).flatMap(Function.identity())
                .toList();
    }

    /**
     * Whether an amount of a product that is there after the import converts, by what this import only plans too. After
     * all products are planned.
     */
    boolean isWayPlanned(ConversionQuery query, ProductTarget target) {
        ProductDraft draft = products.after(target);
        return draft != null && !(converted(query, target, draft.links().parentProductId())
                instanceof ConversionOutcome.NoPath);
    }

    /** Their ids do not matter: a level has one conversion for a pair of units at most. */
    private Stream<CandidateConversion> candidates(List<ConversionPlan.Conversion> conversions,
            ResolutionLevel level) {
        return conversions.stream().map(conversion -> new CandidateConversion(0, conversion.from(), conversion.to(),
                conversion.factor(), level, isMeasure(conversion.from()) && isMeasure(conversion.to())));
    }

    /** A unit whose kind is still asked counts as none, like the kind that is proposed. */
    private boolean isMeasure(long unitId) {
        return measures.computeIfAbsent(unitId, id -> {
            UnitDraft unit = basics.units().draftOf(id);
            return unit != null && unit.kind().isMeasure();
        });
    }

    /** A product that was refused when it was saved keeps the conversions it had. */
    private List<ConversionPlan.Conversion> conversionsOf(long productId, @Nullable ProductTarget target) {
        ConversionPlan plan = target == null || products.isRefused(target) ? null : plans.get(target);
        return plan == null ? storedOf(productId).stream().map(ConversionPlan.Conversion::of).toList() : plan.after();
    }
}
