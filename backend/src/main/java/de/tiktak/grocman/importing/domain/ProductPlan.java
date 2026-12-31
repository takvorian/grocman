package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.domain.ConversionView;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductSync;
import de.tiktak.grocman.masterdata.domain.StoredProduct;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Decides what becomes of the products of Grocy (FM-IMP-1, FM-IMP-3) and saves them together: names, parents and
 * children are judged by what all of them make of the products. What the rules of GrocMan refuse for one product is a
 * message about it and leaves it as it is.
 */
final class ProductPlan {

    private static final ImportEntity ENTITY = ImportEntity.PRODUCT;
    static final String STOCK_UNIT = "qu_id_stock";
    private static final List<String> UNITS = List.of(STOCK_UNIT, "qu_id_purchase", "qu_id_consume");

    private final ProductSync products;
    private final StageContext context;
    private final ImportedBasics basics;
    private final KnownOrigins known;
    private final ProductAssignment assignment;
    private final Map<ProductTarget, ProductDraft> drafts = new LinkedHashMap<>();
    /** What is saved, in the order of {@link #changing}. */
    private final List<ProductTarget> changing = new ArrayList<>();
    private final Map<ProductTarget, ProductSync.Result> results = new HashMap<>();
    private @Nullable ProductParents parents;

    ProductPlan(ProductSync products, ImportMappings mappings, StageContext context, GrocyRecord.Table table) {
        this.products = products;
        this.context = context;
        this.basics = context.handover().basics();
        this.known = mappings.of(ImportSource.GROCY, ENTITY);
        this.assignment = new ProductAssignment(table, products.findAll(), known, context);
        targets().stream().filter(ProductTarget::follows).filter(target -> !hasUsableStockUnit(target))
                .forEach(ProductTarget::leaveOut);
    }

    List<ProductTarget> targets() {
        return assignment.targets();
    }

    @Nullable ProductTarget target(long grocyId) {
        return assignment.target(grocyId);
    }

    /** @param id in GrocMan, or the one below 0 of a product the import creates */
    @Nullable ProductTarget withId(long id) {
        return assignment.withId(id);
    }

    /** What a product that follows Grocy is after the import. */
    ProductDraft draft(ProductTarget target) {
        return Objects.requireNonNull(drafts.get(target), "it follows Grocy");
    }

    /** What a product is after the import; {@code null} when it is not taken over. As planned, not as saved. */
    @Nullable ProductDraft after(ProductTarget target) {
        return target.follows() ? draft(target) : target.current();
    }

    /** A product of GrocMan as it is planned to be after the import; the id is below 0 for one the import creates. */
    record Planned(long id, ProductDraft draft) {
    }

    /**
     * What GrocMan has of a row of Grocy after the import; {@code null}: nothing. A row that cannot be taken over this
     * time is still the product it became before, which stays as it is.
     */
    @Nullable Planned planned(long grocyId) {
        ProductTarget target = target(grocyId);
        StoredProduct leftOut = assignment.ofLeftOutRow(grocyId);
        if (target == null) {
            return leftOut == null ? null : new Planned(leftOut.id(), leftOut.draft());
        }
        ProductDraft draft = after(target);
        return draft == null ? null : new Planned(target.id(), draft);
    }

    /** What a product of GrocMan is called after the import, also one Grocy no longer has; {@code null}: deleted. */
    @Nullable String nameOf(long id) {
        return assignment.stored().containsKey(id) ? nameAfterwards(id) : null;
    }

    /** Whether the rules refused it when it was saved: nothing about it has changed. */
    boolean isRefused(ProductTarget target) {
        ProductSync.Result result = results.get(target);
        return result != null && !result.refusals().isEmpty();
    }

    void plan(GrocyRecord.Table table, boolean energyInKilojoules, TareWeights tares, DatedStock dated) {
        List<ProductTarget> following = targets().stream().filter(ProductTarget::follows).toList();
        new ProductNumbering(assignment.unchangedProducts(), context.report()).giveNames(following);
        parents = new ProductParents(assignment, context.report());
        ProductFields fields = new ProductFields(basics, context.report(), products.newProduct(), tares,
                energyInKilojoules, dated);
        for (ProductTarget target : following) {
            ProductDraft draft = fields.draft(target, stockUnit(target).id(), parents.parentOf(target));
            drafts.put(target, draft);
            sayUnitChange(target, draft);
            if (context.handover().isPreview()) {
                sayParents(target);
            }
            if (!draft.equals(target.current())) {
                changing.add(target);
            }
        }
        targets().stream().filter(target -> target.treatment() == ProductTarget.Treatment.RECOGNISED)
                .forEach(this::sayRecognised);
        sayCounts(table, following);
    }

    // --- Units ------------------------------------------------------------------------------------------------------

    private @Nullable RecordTarget<?> stockUnitOf(ProductTarget target) {
        return basics.units().target(target.record().row().reference(STOCK_UNIT).orElse(0));
    }

    private RecordTarget<?> stockUnit(ProductTarget target) {
        return Objects.requireNonNull(stockUnitOf(target), "checked before");
    }

    /** FM-P-1: no product without a stock unit. */
    private boolean hasUsableStockUnit(ProductTarget target) {
        RecordTarget<?> unit = stockUnitOf(target);
        if (unit == null) {
            context.report().say(target.ref(), ImportMessageCode.STOCK_UNIT_MISSING,
                    ImportArgument.text(stockUnitAsSent(target)));
            return false;
        }
        ProductDraft current = target.current();
        if (!unit.isActive() && (current == null || !Objects.equals(current.links().stockUnitId(), unit.id()))) {
            context.report().say(target.ref(), ImportMessageCode.STOCK_UNIT_INACTIVE,
                    ImportArgument.text(unit.name()));
            return false;
        }
        return true;
    }

    /** The number of the unit, 0 for none, or whatever Grocy has in its place. */
    private static String stockUnitAsSent(ProductTarget target) {
        GrocyRow row = target.record().row();
        return row.isUnreadableReference(STOCK_UNIT) ? row.asSent(STOCK_UNIT)
                : Long.toString(row.reference(STOCK_UNIT).orElse(0));
    }

    /** The stock import has to convert where the units differ. */
    private void sayRecognised(ProductTarget target) {
        ProductDraft current = Objects.requireNonNull(target.current(), "recognised ones are stored");
        RecordTarget<?> unit = stockUnitOf(target);
        long present = Objects.requireNonNull(current.links().stockUnitId(), "required");
        if (unit != null && unit.id() == present) {
            context.report().say(target.ref(), ImportMessageCode.RECOGNISED, ImportArgument.text(current.name()));
            return;
        }
        context.report().say(target.ref(), ImportMessageCode.RECOGNISED_OTHER_UNIT,
                ImportArgument.text(current.name()), ImportArgument.text(basics.units().nameOf(present)),
                ImportArgument.text(unit == null ? stockUnitAsSent(target) : unit.name()));
    }

    /** FM-U-6: whether stock and amounts can follow is found out when the product is saved. */
    private void sayUnitChange(ProductTarget target, ProductDraft draft) {
        ProductDraft current = target.current();
        Long present = current == null ? null : current.links().stockUnitId();
        Long planned = Objects.requireNonNull(draft.links().stockUnitId(), "required");
        if (present != null && !present.equals(planned)) {
            context.report().sayInPreview(target.ref(), ImportMessageCode.STOCK_UNIT_CHANGE_NOT_CHECKED,
                    ImportArgument.text(basics.units().nameOf(present)),
                    ImportArgument.text(basics.units().nameOf(planned)));
        }
    }

    // --- What is said once ------------------------------------------------------------------------------------------

    private void sayCounts(GrocyRecord.Table table, List<ProductTarget> following) {
        StageReport report = context.report();
        sayCount(ImportMessageCode.OPENED_COUNTS_AS_MISSING, following.stream()
                .filter(target -> ProductFields.countsOpenedAsMissing(target.record().row())).count());
        sayCount(ImportMessageCode.GONE_IN_SOURCE,
                known.goneInSource(table.numbers()::contains, assignment.stored().keySet()));
        sayUnitsCalledOtherwise(following);
        DroppedField.sayAll(table.rows(), report);
    }

    private void sayCount(ImportMessageCode code, long number) {
        if (number > 0) {
            context.report().say(ENTITY, code, ImportArgument.number(number));
        }
    }

    /** FM-IMP-1: the amounts of these products are in the unit of GrocMan the one of Grocy was mapped to. */
    private void sayUnitsCalledOtherwise(List<ProductTarget> following) {
        Map<Long, Integer> uses = new LinkedHashMap<>();
        for (ProductTarget target : following) {
            UNITS.stream().map(column -> target.record().row().reference(column).orElse(0)).distinct()
                    .filter(basics.units()::isCalledOtherwise).forEach(unit -> uses.merge(unit, 1, Integer::sum));
        }
        uses.forEach((unit, count) -> context.report().say(ENTITY, ImportMessageCode.UNIT_CALLED_OTHERWISE,
                ImportArgument.text(Objects.requireNonNull(basics.units().record(unit)).name()),
                ImportArgument.text(Objects.requireNonNull(basics.units().target(unit)).name()),
                ImportArgument.number(count)));
    }

    // --- Saving -----------------------------------------------------------------------------------------------------

    /**
     * What must not change any more from the first change on: the products that change and the parents chosen, by the
     * version they were read with.
     *
     * @param conversions of products, of which nothing else needs to change
     */
    Map<Long, Long> versionsToLock(List<PlannedConversion> conversions) {
        Map<Long, Long> versions = new HashMap<>();
        for (ProductTarget target : changing) {
            addVersion(target.stored(), versions);
            Long parentId = draft(target).links().parentProductId();
            addVersion(parentId == null ? null : assignment.stored().get(parentId), versions);
        }
        conversions.forEach(conversion -> addVersion(conversion.product().stored(), versions));
        return versions;
    }

    private static void addVersion(@Nullable StoredProduct product, Map<Long, Long> versions) {
        if (product != null) {
            versions.put(product.id(), product.version());
        }
    }

    /** One change for every product, to be carried out once {@link #save} has saved them. */
    List<PlannedChange> changes() {
        return targets().stream().map(this::change).toList();
    }

    private PlannedChange change(ProductTarget target) {
        StoredProduct stored = target.stored();
        boolean created = stored == null || known.isCreatedByImport(stored.id());
        if (drafts.containsKey(target) && !draft(target).equals(target.current())) {
            return new PlannedChange(ENTITY, stored == null ? Outcome.CREATED : Outcome.UPDATED,
                    () -> saved(target, created));
        }
        Outcome outcome = target.follows() || target.treatment() == ProductTarget.Treatment.RECOGNISED
                ? Outcome.UNCHANGED : Outcome.SKIPPED;
        return PlannedChange.of(ENTITY, outcome, () -> {
            sayParents(target);
            if (stored != null) {
                note(target, stored.id(), created);
            }
        });
    }

    private void note(ProductTarget target, long id, boolean created) {
        context.origins().note(known.of(target.ref()), ImportSource.GROCY, target.ref(), id, created);
    }

    private Outcome saved(ProductTarget target, boolean created) {
        ProductSync.Result result = Objects.requireNonNull(results.get(target), "saved with all others");
        if (!result.refusals().isEmpty()) {
            context.report().nothingChanged(target.ref());
        } else if (result.parentRefused()) {
            sayParentRefused(target, result.keptParentId());
        } else {
            sayParents(target);
        }
        result.refusals().forEach(refusal -> sayRefused(target, refusal));
        Long id = result.id();
        if (id == null) {
            return Outcome.SKIPPED;
        }
        if (target.stored() == null) {
            target.created(id);
        }
        note(target, id, created);
        return !result.refusals().isEmpty() ? Outcome.SKIPPED : target.stored() == null ? Outcome.CREATED
                : result.changed() ? Outcome.UPDATED : Outcome.UNCHANGED;
    }

    /** With the names as they are now: after saving in a run, as planned in a preview. */
    private void sayParents(ProductTarget target) {
        if (parents != null) {
            parents.sayings(target).forEach(saying -> context.report().say(target.ref(), saying.code(),
                    saying.first(), ImportArgument.text(nameAfterwards(saying.parentId()))));
        }
    }

    private void sayParentRefused(ProductTarget target, @Nullable Long keptParentId) {
        if (keptParentId == null) {
            context.report().say(target.ref(), ImportMessageCode.PARENT_MISSING,
                    ImportArgument.number(target.record().row().reference(ProductParents.PARENT).orElse(0)));
            return;
        }
        long planned = Objects.requireNonNull(draft(target).links().parentProductId(), "it was refused");
        ProductTarget ofGrocy = withId(planned);
        context.report().say(target.ref(), ImportMessageCode.PARENT_KEPT,
                ImportArgument.text(ofGrocy != null ? ofGrocy.record().name() : storedName(planned)),
                ImportArgument.text(nameAfterwards(keptParentId)));
    }

    private String storedName(long id) {
        return Objects.requireNonNull(assignment.stored().get(id), "a product of GrocMan").draft().name();
    }

    /** What a product of GrocMan is called now that everything is saved. */
    private String nameAfterwards(long id) {
        ProductTarget target = withId(id);
        return target == null || target.stored() != null && isRefused(target) ? storedName(id) : target.name();
    }

    /**
     * Saves every product and conversion that changes, together.
     *
     * @param refused see {@link ProductSync#save}
     */
    void save(List<PlannedConversion> conversions, Map<Long, List<FieldViolation>> refused) {
        if (changing.isEmpty() && conversions.isEmpty()) {
            return;
        }
        Map<Long, Integer> positions = new HashMap<>();
        for (int position = 0; position < changing.size(); position++) {
            positions.put(changing.get(position).id(), position);
        }
        ProductSync.Saved saved = products.save(changing.stream().map(target -> {
            StoredProduct stored = target.stored();
            ProductDraft draft = draft(target);
            Long parentId = draft.links().parentProductId();
            boolean newParent = parentId != null && parentId < 0;
            return new ProductSync.Entry(stored == null ? null : stored.id(),
                    newParent ? draft.withoutParent() : draft, newParent ? positions.get(parentId) : null);
        }).toList(), conversions.stream().map(conversion -> {
            StoredProduct stored = conversion.product().stored();
            ConversionView replaced = conversion.replaced();
            return new ProductSync.OwnConversion(stored == null ? null : stored.id(),
                    stored == null ? positions.get(conversion.product().id()) : null,
                    replaced == null ? null : replaced.id(), replaced == null ? 0 : replaced.version(),
                    conversion.draft());
        }).toList(), refused);
        for (int position = 0; position < changing.size(); position++) {
            results.put(changing.get(position), saved.products().get(position));
        }
        for (int position = 0; position < conversions.size(); position++) {
            conversions.get(position).saved(saved.conversions().get(position));
        }
    }

    private void sayRefused(ProductTarget target, FieldViolation refusal) {
        context.report().say(target.ref(), ImportMessageCode.PRODUCT_REFUSED,
                ProductField.of(refusal.field()).label(), ImportArgument.rule(refusal));
    }
}
