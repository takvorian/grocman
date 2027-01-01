package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.domain.BarcodeCodes;
import de.tiktak.grocman.masterdata.domain.BarcodeDraft;
import de.tiktak.grocman.masterdata.domain.BarcodeSync;
import de.tiktak.grocman.masterdata.domain.PackageUnits;
import de.tiktak.grocman.masterdata.domain.PackageUnits.UnitOfKind;
import de.tiktak.grocman.masterdata.domain.ProductBarcode;
import de.tiktak.grocman.masterdata.domain.ProductSync;
import de.tiktak.grocman.masterdata.domain.StoredBarcode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Decides what becomes of the barcodes of Grocy (FM-IMP-1, FM-IMP-3, FM-P-4) and saves them together. A barcode that
 * cannot be taken over costs only itself.
 */
final class BarcodePlan {

    private static final ImportEntity ENTITY = ImportEntity.BARCODE;
    private static final String PRODUCT = "product_id";
    private static final String CODE = BarcodeTarget.CODE;
    private static final String UNIT = "qu_id";
    private static final String AMOUNT = "amount";
    private static final String STORE = "shopping_location_id";
    private static final String NOTE = "note";

    private final BarcodeSync barcodes;
    private final ProductSync productSync;
    private final StageContext context;
    private final StageReport report;
    private final ImportedBasics basics;
    private final BarcodeProducts products;
    private final KnownOrigins known;
    private final References references;
    /** What is saved, in this order. */
    private final Map<BarcodeTarget, BarcodeDraft> changing = new LinkedHashMap<>();
    private final Map<BarcodeTarget, BarcodeSync.Result> results = new HashMap<>();
    /** Barcodes whose content stays although Grocy does not state it. */
    private int keptContents;

    BarcodePlan(BarcodeSync barcodes, ProductSync productSync, ImportMappings mappings, StageContext context) {
        this.barcodes = barcodes;
        this.productSync = productSync;
        this.context = context;
        this.report = context.report();
        this.basics = context.handover().basics();
        this.products = new BarcodeProducts(context.handover(), productSync.findAll());
        this.known = mappings.of(ImportSource.GROCY, ENTITY);
        this.references = new References(report);
    }

    /** The content of a package; both or none. */
    private record Content(@Nullable BigDecimal amount, @Nullable Long unitId) {

        private static Content of(@Nullable BarcodeDraft present) {
            return present == null ? new Content(null, null) : new Content(present.amount(), present.unitId());
        }
    }

    List<PlannedChange> plan(List<GrocyRow> rows) {
        report.read(ENTITY, rows.size());
        List<StoredBarcode> stored = barcodes.findAll();
        List<BarcodeTarget> usable = usable(rows);
        BarcodeAssignment assignment = new BarcodeAssignment(usable, stored, known);
        Set<BarcodeTarget> targets = withoutThoseOfOtherProducts(usable);
        Map<BarcodeTarget, BarcodeAssignment.Holder> withoutCode = assignment
                .withoutCode(target -> targets.contains(target) && isFollowing(target));
        List<PlannedChange> changes = new ArrayList<>(targets.stream()
                .map(target -> withoutCode.containsKey(target) ? leftOut(target, withoutCode.get(target))
                        : change(target)).toList());
        for (int others = rows.size() - targets.size(); others > 0; others--) {
            changes.add(PlannedChange.skipped(ENTITY));
        }
        sayCounts(rows, stored);
        return changes;
    }

    // --- Which are taken over ---------------------------------------------------------------------------------------

    private List<BarcodeTarget> usable(List<GrocyRow> rows) {
        List<BarcodeTarget> usable = new ArrayList<>();
        Map<Long, List<GrocyRow>> withoutProduct = new LinkedHashMap<>();
        for (GrocyRow row : rows) {
            if (sayNotReadable(row)) {
                continue;
            }
            ProductTarget product = products.target(row.reference(PRODUCT).orElse(0));
            if (product == null) {
                withoutProduct.computeIfAbsent(row.reference(PRODUCT).orElse(0), id -> new ArrayList<>()).add(row);
                continue;
            }
            BarcodeTarget target = new BarcodeTarget(row, product);
            FieldViolation refusal = BarcodeCodes.violation("", target.code()).orElse(null);
            if (row.holdsKey()) {
                report.say(target.ref(), ImportMessageCode.KEY_IN_TEXT);
            } else if (refusal != null) {
                report.say(target.ref(), ImportMessageCode.BARCODE_NOT_USABLE, ImportArgument.rule(refusal));
            } else {
                usable.add(target);
            }
        }
        withoutProduct.forEach((product, left) -> report.say(
                SourceRef.of(ENTITY, left.getFirst().id(), Long.toString(product)),
                ImportMessageCode.BARCODES_WITHOUT_PRODUCT, ImportArgument.number(product),
                ImportArgument.number(left.size())));
        return usable;
    }

    /** Whether nobody knows which barcode of which product it is. */
    private boolean sayNotReadable(GrocyRow row) {
        String column = row.isUnreadableReference(PRODUCT) ? PRODUCT : row.isUnreadableText(CODE) ? CODE : null;
        if (column == null) {
            return false;
        }
        String name = Objects.requireNonNullElse(row.text(CODE), Long.toString(row.id()));
        report.sayLeftOut(SourceRef.of(ENTITY, row.id(), name), column, row.asSent(column));
        return true;
    }

    /** D84 f: a product that no import created gets nothing from it; what it has already is only recognised. */
    private Set<BarcodeTarget> withoutThoseOfOtherProducts(List<BarcodeTarget> usable) {
        Map<Boolean, List<BarcodeTarget>> parts = usable.stream().collect(Collectors.partitioningBy(
                target -> target.product().isOfImport() || target.stored() != null));
        Map<ProductTarget, List<BarcodeTarget>> left = parts.get(false).stream()
                .collect(Collectors.groupingBy(BarcodeTarget::product, LinkedHashMap::new, Collectors.toList()));
        left.forEach((product, targets) -> report.say(
                SourceRef.of(ENTITY, targets.getFirst().row().id(), product.name()),
                ImportMessageCode.BARCODES_OF_OTHER_PRODUCT, ImportArgument.number(targets.size())));
        return new LinkedHashSet<>(parts.get(true));
    }

    /** Whether it gets what Grocy says. */
    private boolean isFollowing(BarcodeTarget target) {
        return target.stored() == null || target.isOfImport() && context.behaviour() == ImportBehaviour.UPDATE;
    }

    private PlannedChange leftOut(BarcodeTarget target, BarcodeAssignment.Holder holder) {
        BarcodeTarget other = holder.target();
        if (other == null) {
            report.say(target.ref(), ImportMessageCode.BARCODE_TAKEN, ImportArgument.text(
                    products.nameOf(Objects.requireNonNull(holder.stored(), "else it is one of Grocy").productId())));
        } else {
            report.say(target.ref(), ImportMessageCode.BARCODE_REPEATED,
                    ImportArgument.text(holder.code(target.key())),
                    ImportArgument.number(other.row().id()), ImportArgument.text(other.product().name()));
        }
        return PlannedChange.skipped(ENTITY);
    }

    // --- Values -----------------------------------------------------------------------------------------------------

    private PlannedChange change(BarcodeTarget target) {
        StoredBarcode stored = target.stored();
        if (stored != null && !target.isOfImport()) {
            report.say(target.ref(), ImportMessageCode.RECOGNISED, ImportArgument.text(stored.draft().barcode()));
            return noted(target, stored, Outcome.UNCHANGED);
        }
        if (stored != null && !isFollowing(target)) {
            return noted(target, stored, Outcome.SKIPPED);
        }
        BarcodeDraft draft = draft(target);
        if (stored != null && stored.says(draft)) {
            return noted(target, stored, Outcome.UNCHANGED);
        }
        changing.put(target, draft);
        return new PlannedChange(ENTITY, stored == null ? Outcome.CREATED : Outcome.UPDATED, () -> saved(target));
    }

    private PlannedChange noted(BarcodeTarget target, StoredBarcode stored, Outcome outcome) {
        return PlannedChange.of(ENTITY, outcome, () -> note(target, stored.id()));
    }

    private BarcodeDraft draft(BarcodeTarget target) {
        BarcodeDraft present = target.stored() == null ? null : target.stored().draft();
        Content content = content(target, Content.of(present));
        return new BarcodeDraft(target.code(), content.amount(), content.unitId(),
                store(target, present == null ? null : present.storeId()), null,
                note(target, present == null ? null : present.note()));
    }

    private @Nullable Long store(BarcodeTarget target, @Nullable Long present) {
        GrocyRow row = target.row();
        if (row.isUnreadableReference(STORE)) {
            report.sayNotReadable(target.ref(), row, STORE);
            return present;
        }
        return references.find(target.ref(), BarcodeField.STORE.label(), basics.stores(),
                row.reference(STORE).orElse(0), present);
    }

    private @Nullable String note(BarcodeTarget target, @Nullable String present) {
        if (target.row().isUnreadableText(NOTE)) {
            report.sayNotReadable(target.ref(), target.row(), NOTE);
            return present;
        }
        String sent = target.row().text(NOTE);
        if (sent == null) {
            return null;
        }
        String storable = LogText.storable(sent);
        if (storable.length() < sent.length()) {
            report.say(target.ref(), ImportMessageCode.NOTE_CHARACTERS_REMOVED);
        }
        String note = UniqueNames.displayName(storable);
        if (note.length() > ProductBarcode.NOTE_MAX_LENGTH) {
            report.say(target.ref(), ImportMessageCode.NOTE_SHORTENED,
                    ImportArgument.number(ProductBarcode.NOTE_MAX_LENGTH));
            note = UniqueNames.displayName(LogText.cut(note, ProductBarcode.NOTE_MAX_LENGTH));
        }
        return note.isEmpty() ? null : note;
    }

    /**
     * FM-P-4, D40: the content is taken as the source says it, unless it would become a conversion of the barcode that
     * contradicts what the product itself says about its package: the bottle of a product bought by the crate. Where
     * the source states no content that can be taken over, the present one stays, whoever entered it.
     */
    private Content content(BarcodeTarget target, Content present) {
        GrocyRow row = target.row();
        BigDecimal sent = row.number(AMOUNT);
        if (sent == null) {
            return notStated(present, () -> {
                if (row.isUnreadable(AMOUNT)) {
                    report.sayNotReadable(target.ref(), row, AMOUNT);
                }
            });
        }
        if (row.isUnreadableReference(UNIT)) {
            return notStated(present, () -> report.sayNotReadable(target.ref(), row, UNIT));
        }
        StorableAmount amount = StorableAmount.of(sent);
        if (amount == null || amount.isZero()) {
            return notStated(present, () -> report.say(target.ref(), ImportMessageCode.VALUE_NOT_USABLE,
                    BarcodeField.CONTENT.label(), ImportArgument.number(sent)));
        }
        long grocyUnit = row.reference(UNIT)
                .orElseGet(() -> target.product().record().row().reference(ProductPlan.STOCK_UNIT).orElse(0));
        if (grocyUnit == 0) { // Grocy counts it in the stock unit, and nobody knows which that is
            return notStated(present, () -> report.say(target.ref(), ImportMessageCode.BARCODE_CONTENT_WITHOUT_UNIT,
                    ImportArgument.number(sent)));
        }
        RecordTarget<?> unit = basics.units().target(grocyUnit);
        if (unit == null || !unit.isActive() && !Objects.equals(present.unitId(), unit.id())) {
            return notStated(present, () -> references.find(target.ref(), BarcodeField.CONTENT.label(),
                    basics.units(), grocyUnit, present.unitId()));
        }
        ImportArgument[] contradiction = contradiction(target, sent, unit);
        if (contradiction != null) {
            return notStated(present, () -> report.say(target.ref(), ImportMessageCode.BARCODE_CONTENT_DIFFERS,
                    contradiction));
        }
        if (amount.isRounded()) {
            report.say(target.ref(), ImportMessageCode.AMOUNT_ROUNDED, BarcodeField.CONTENT.label(),
                    ImportArgument.number(sent), ImportArgument.number(amount.amount()));
        }
        sayWithoutWay(target, unit);
        return new Content(amount.amount(), unit.id());
    }

    /** @param reason says why the barcode has no content; not said while it has one */
    private Content notStated(Content present, Runnable reason) {
        if (present.amount() == null) {
            reason.run();
        } else {
            keptContents++;
        }
        return present;
    }

    /** Whether the content becomes a conversion of the barcode: "1 package = content". */
    private static boolean isConversion(@Nullable UnitOfKind packageUnit, long unitId) {
        return packageUnit != null && packageUnit.id() != unitId;
    }

    /** What is to be said when the product says that its package holds something else, else {@code null}. */
    private ImportArgument @Nullable [] contradiction(BarcodeTarget target, BigDecimal sent, RecordTarget<?> unit) {
        UnitOfKind packageUnit = products.packageUnit(target.product());
        if (packageUnit == null || !isConversion(packageUnit, unit.id())) {
            return null;
        }
        PackageUnits.Comparison product = PackageUnits.compare(packageUnit, sent, unit.id(),
                products.stockUnitId(target.product()), products.conversions(target.product()));
        return product == null || product.isSame() ? null : new ImportArgument[] {ImportArgument.number(sent),
                ImportArgument.text(unit.name()), ImportArgument.text(basics.units().nameOf(packageUnit.id())),
                ImportArgument.number(product.ofOne())};
    }

    /** A content that is no conversion itself is of use only in a unit the product knows. */
    private void sayWithoutWay(BarcodeTarget target, RecordTarget<?> unit) {
        long stockUnitId = products.stockUnitId(target.product());
        if (!isConversion(products.packageUnit(target.product()), unit.id())
                && !PackageUnits.isConvertible(unit.id(), stockUnitId, products.conversions(target.product()))) {
            report.say(target.ref(), ImportMessageCode.BARCODE_UNIT_NOT_CONVERTIBLE, ImportArgument.text(unit.name()),
                    ImportArgument.text(basics.units().nameOf(stockUnitId)));
        }
    }

    // --- What is said once ------------------------------------------------------------------------------------------

    private void sayCounts(List<GrocyRow> rows, List<StoredBarcode> stored) {
        sayCount(ImportMessageCode.BARCODE_PRICES_LEFT_OUT, rows.stream().map(row -> row.number("last_price"))
                .filter(price -> price != null && price.signum() > 0).count());
        sayCount(ImportMessageCode.BARCODE_CONTENTS_KEPT, keptContents);
        Set<String> numbers = rows.stream().map(row -> Long.toString(row.id())).collect(Collectors.toSet());
        sayCount(ImportMessageCode.GONE_IN_SOURCE, known.goneInSource(numbers::contains,
                stored.stream().map(StoredBarcode::id).collect(Collectors.toSet())));
    }

    private void sayCount(ImportMessageCode code, long number) {
        if (number > 0) {
            report.say(ENTITY, code, ImportArgument.number(number));
        }
    }

    // --- Saving -----------------------------------------------------------------------------------------------------

    private void note(BarcodeTarget target, long id) {
        context.origins().note(known.of(target.ref()), ImportSource.GROCY, target.ref(), id, target.isOfImport());
    }

    /** The first change saves all. */
    private Outcome saved(BarcodeTarget target) {
        if (results.isEmpty()) {
            saveAll();
        }
        BarcodeSync.Result result = Objects.requireNonNull(results.get(target), "saved with all others");
        if (!result.refusals().isEmpty()) {
            report.nothingChanged(target.ref());
        }
        result.refusals().forEach(refusal -> report.say(target.ref(), ImportMessageCode.BARCODE_REFUSED,
                BarcodeField.of(refusal.field()).label(), ImportArgument.rule(refusal)));
        if (result.id() != null) {
            note(target, result.id());
        }
        return !result.refusals().isEmpty() ? Outcome.SKIPPED
                : target.stored() == null ? Outcome.CREATED : Outcome.UPDATED;
    }

    private void saveAll() {
        List<BarcodeTarget> targets = List.copyOf(changing.keySet());
        productSync.lock(products.versions(targets.stream().map(BarcodeTarget::product).toList()));
        List<BarcodeSync.Result> saved = barcodes.save(targets.stream().map(target -> new BarcodeSync.Entry(
                target.stored(), target.product().id(), changing.get(target))).toList());
        for (int position = 0; position < saved.size(); position++) {
            results.put(targets.get(position), saved.get(position));
        }
    }
}
