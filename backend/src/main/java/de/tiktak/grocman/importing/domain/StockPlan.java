package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.importing.domain.StockReferences.Place;
import de.tiktak.grocman.importing.domain.StockReferences.StockedProduct;
import de.tiktak.grocman.masterdata.domain.ConversionQuery;
import de.tiktak.grocman.stock.domain.KnownStock;
import de.tiktak.grocman.stock.domain.SourceStock;
import de.tiktak.grocman.stock.domain.StockDecision;
import de.tiktak.grocman.stock.domain.StockSync;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Decides what becomes of the stock of Grocy (FM-IMP-1, FM-IMP-3, D84) and has it booked together. A row is the entry
 * it became before; an entry on which something was booked in GrocMan since stays as it is, all others follow Grocy.
 */
final class StockPlan {

    private static final ImportEntity ENTITY = ImportEntity.STOCK_ENTRY;
    private static final String UNKNOWN_UNIT = "server.import.unknownUnit";
    /** Nothing becomes of a row with one of these. */
    private static final Set<StockDecision.Kind> LEFT_OUT = EnumSet.of(StockDecision.Kind.NOT_CONVERTIBLE,
            StockDecision.Kind.AMOUNT_NOT_STORABLE, StockDecision.Kind.TOO_SMALL);
    private final StockSync stock;
    private final KnownOrigins known;
    private final StageContext context;
    private final StageReport report;
    private final StockReferences references;
    private final StockFields fields;
    private final String currency;
    private final boolean follow;
    /** Every entry an import has created, by id. */
    private final Map<Long, KnownStock> entries;
    /** Those Grocy still has, or has in a way that cannot be taken over: they are not gone. */
    private final Set<Long> kept = new HashSet<>();
    private final List<PlannedChange> changes = new ArrayList<>();
    /** What is booked together: entries that are created or changed ... */
    private final List<StockDecision> changing = new ArrayList<>();
    /** ... and those Grocy no longer has. */
    private final List<KnownStock> gone = new ArrayList<>();
    /** Products of GrocMan of whose stock in Grocy nobody knows everything. */
    private final Set<Long> unsureProducts = new HashSet<>();
    private @Nullable List<Long> booked;

    StockPlan(StockSync stock, KnownOrigins known, StageContext context, StockReferences references, String currency) {
        this.stock = stock;
        this.known = known;
        this.context = context;
        this.report = context.report();
        this.references = references;
        this.fields = new StockFields(report, references);
        this.currency = currency;
        this.follow = context.behaviour() == ImportBehaviour.UPDATE;
        this.entries = stock.find(known.internalIds().values());
    }

    /**
     * A row that is imported.
     *
     * @param amount in the unit of Grocy, after setting off what is below 0
     * @param entry the one it is
     */
    record Item(GrocyStockRow row, BigDecimal amount, StockedProduct product, @Nullable KnownStock entry) {

        SourceRef ref() {
            return SourceRef.of(ENTITY, row.id(), product.name());
        }
    }

    List<PlannedChange> plan(List<GrocyStockRow> rows) {
        Set<String> unsure = rows.stream().filter(row -> row.product() == 0).map(GrocyStockRow::stockId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        StockSetOff settled = StockSetOff.of(rows.stream().filter(row -> row.product() != 0).toList(), unsure);
        settled.unsure().forEach(this::leaveUnsure);
        leaveOutWithoutProduct(rows, Set.copyOf(settled.unsure()));
        settled.contradictions().stream().filter(found -> isUsable(found.row())).forEach(this::sayContradiction);
        List<StockSetOff.Taken> taken = settled.taken().stream().filter(part -> isUsable(part.row())).toList();
        skip(rows.size() - changes.size() - taken.size());
        List<Item> items = taken.stream().map(this::item).toList();
        decide(sources(items));
        findGone(rows);
        saySums();
        return changes;
    }

    // --- Rows that are left out -------------------------------------------------------------------------------------

    private void skip(int rows) {
        for (int row = 0; row < rows; row++) {
            changes.add(PlannedChange.skipped(ENTITY));
        }
    }

    /** The row stays out, but Grocy has it: an entry it became before is not closed. */
    private void leaveOut(GrocyStockRow row) {
        Long entry = known.idOf(row.id());
        if (entry != null) {
            kept.add(entry);
        }
        skip(1);
    }

    /**
     * What cannot be read neither closes nor changes what is there (FM-IMP-3). This comes before everything else that
     * keeps a row out: whatever that is, nobody knows how much of the product there is (D86).
     */
    private void leaveUnsure(GrocyStockRow row) {
        StockedProduct product = references.products().get(row.product());
        KnownStock entry = entryOf(row);
        Long productId = references.idOf(row.product());
        SourceRef ref = SourceRef.of(ENTITY, row.id(), productId == null && entry != null ? entry.productName()
                : references.nameOf(row.product()));
        BigDecimal amount = row.amount();
        if (amount != null && row.isStockIdUnreadable()) {
            report.sayLeftOut(ref, GrocyStockRow.STOCK_ID, row.sent(GrocyStockRow.STOCK_ID));
        } else if (amount != null) { // without stock_id only an amount below 0 is unsure
            report.say(ref, row.stockId() == null ? ImportMessageCode.STOCK_NEGATIVE_OF_UNKNOWN
                    : ImportMessageCode.STOCK_UNSURE, ImportArgument.number(amount), unitOf(product));
        } else if (row.isAbsent(GrocyStockRow.AMOUNT)) {
            report.say(ref, ImportMessageCode.STOCK_AMOUNT_ABSENT);
        } else {
            report.say(ref, ImportMessageCode.STOCK_AMOUNT_NOT_READABLE,
                    ImportArgument.text(row.sent(GrocyStockRow.AMOUNT)));
        }
        if (productId != null) {
            unsureProducts.add(productId);
        } else if (entry != null) {
            unsureProducts.add(entry.productId());
        }
        leaveOut(row);
    }

    private @Nullable KnownStock entryOf(GrocyStockRow row) {
        Long id = known.idOf(row.id());
        return id == null ? null : entries.get(id);
    }

    private static ImportArgument unitOf(@Nullable StockedProduct product) {
        return product != null && product.unitId() != null ? ImportArgument.text(product.unit())
                : ImportArgument.key(UNKNOWN_UNIT);
    }

    private boolean isUsable(GrocyStockRow row) {
        StockedProduct product = references.products().get(row.product());
        return product != null && product.tracked() && product.unitId() != null;
    }

    /** @param unsure those among them that are left out already; they count here as well */
    private void leaveOutWithoutProduct(List<GrocyStockRow> rows, Set<GrocyStockRow> unsure) {
        Map<Long, List<GrocyStockRow>> without = new LinkedHashMap<>();
        for (GrocyStockRow row : rows) {
            if (!isUsable(row)) {
                without.computeIfAbsent(row.product(), _ -> new ArrayList<>()).add(row);
                if (!unsure.contains(row)) {
                    leaveOut(row);
                }
            }
        }
        if (!rows.isEmpty() && references.products().isEmpty()
                && rows.stream().allMatch(row -> references.idOf(row.product()) == null)) {
            report.say(ENTITY, ImportMessageCode.STOCK_WITHOUT_PRODUCTS, ImportArgument.number(rows.size()));
        } else {
            without.getOrDefault(0L, List.of()).forEach(this::sayWithoutProduct);
            without.remove(0L);
            without.forEach((product, left) -> sayLeftOut(product, ImportArgument.number(left.size())));
        }
    }

    private void sayLeftOut(long number, ImportArgument rows) {
        StockedProduct product = references.products().get(number);
        if (product == null) {
            report.say(productRef(number), ImportMessageCode.STOCK_PRODUCT_NOT_IMPORTED, rows);
        } else if (!product.tracked()) {
            report.say(productRef(number), ImportMessageCode.STOCK_PRODUCT_NOT_TRACKED, rows);
        } else {
            report.say(productRef(number), ImportMessageCode.STOCK_UNIT_NOT_IMPORTED, rows);
        }
    }

    private void sayWithoutProduct(GrocyStockRow row) {
        KnownStock entry = entryOf(row);
        if (entry != null) {
            unsureProducts.add(entry.productId());
        }
        report.say(SourceRef.of(ENTITY, row.id(), entry == null ? Long.toString(row.id()) : entry.productName()),
                ImportMessageCode.STOCK_PRODUCT_NOT_READABLE);
    }

    private SourceRef productRef(long number) {
        return SourceRef.of(ImportEntity.PRODUCT, number, references.nameOf(number));
    }

    private void sayContradiction(StockSetOff.Contradiction found) {
        StockedProduct product = references.products().get(found.row().product());
        Place place = references.location(found.row().location());
        SourceRef ref = SourceRef.of(ENTITY, found.row().id(), product.name());
        if (found.row().location() == 0) {
            report.say(ref, ImportMessageCode.STOCK_NEGATIVE_NOWHERE, ImportArgument.number(found.present()),
                    ImportArgument.number(found.missing()), ImportArgument.text(product.unit()),
                    ImportArgument.number(found.imported()));
            return;
        }
        ImportArgument where = ImportArgument.text(
                place == null ? Long.toString(found.row().location()) : place.name());
        if (found.missing().signum() == 0) {
            report.say(ref, ImportMessageCode.STOCK_NEGATIVE_ELSEWHERE, where, ImportArgument.number(found.present()),
                    ImportArgument.text(product.unit()), ImportArgument.number(found.imported()));
        } else {
            report.say(ref, ImportMessageCode.STOCK_NEGATIVE, where, ImportArgument.number(found.present()),
                    ImportArgument.number(found.missing()), ImportArgument.text(product.unit()),
                    ImportArgument.number(found.imported()));
        }
    }

    /** Once for every product. */
    private void sayWithoutWay(List<Item> left) {
        left.stream().collect(Collectors.groupingBy(item -> item.row().product(), LinkedHashMap::new,
                Collectors.toList())).forEach((product, items) -> {
                    StockedProduct first = items.getFirst().product();
                    report.say(productRef(product), ImportMessageCode.STOCK_NOT_CONVERTIBLE,
                            ImportArgument.text(first.unit()), ImportArgument.text(first.stockUnit()),
                            ImportArgument.number(items.size()));
                });
    }

    /** Of rows without a way: those whose way this import only plans; a preview cannot say what becomes of them. */
    private boolean isWayPlanned(Item item) {
        ImportedProducts imported = context.handover().isPreview() ? context.handover().products() : null;
        ProductTarget target = imported == null ? null : imported.plan().target(item.row().product());
        return target != null
                && imported.conversions().isWayPlanned(new ConversionQuery(item.amount(), unit(item),
                        item.product().stockUnitId()), target);
    }

    // --- Which entry is which ---------------------------------------------------------------------------------------

    private Item item(StockSetOff.Taken taken) {
        StockedProduct product = references.products().get(taken.row().product());
        KnownStock entry = entryOf(taken.row());
        return new Item(taken.row(), taken.amount(), product, entry != null && isOf(entry, product) ? entry : null);
    }

    /**
     * A number that names another product now is another thing, and one that is there again after it was gone gets a
     * new entry: a used-up one is never opened again by an import.
     */
    private boolean isOf(KnownStock entry, StockedProduct product) {
        return entry.bookedOn() ? entry.productId() == product.id() || !follow
                : !entry.closed() && (entry.productId() == product.id() || !follow);
    }

    /** Whether Grocy decides about its values. */
    private boolean follows(Item item) {
        return item.entry() == null || follow && !item.entry().bookedOn();
    }

    // --- What Grocy says --------------------------------------------------------------------------------------------

    private Map<Item, SourceStock> sources(List<Item> items) {
        Map<Item, @Nullable Long> places = new StockPlaces(context, references, fields)
                .of(items.stream().filter(this::follows).toList());
        Map<Item, SourceStock> sources = new LinkedHashMap<>();
        for (Item item : items) {
            if (!follows(item)) {
                sources.put(item, untold(item));
            } else if (places.containsKey(item)) {
                sources.put(item, told(item, places.get(item)));
            } else {
                leaveOut(item.row());
            }
        }
        return sources;
    }

    /** Of an entry that stays as it is only the amount is compared. */
    private static SourceStock untold(Item item) {
        return new SourceStock(item.entry(), item.product().id(), item.amount(), unit(item),
                item.product().stockUnitId(), null, null, false, null, null, null, false, null, null,
                Long.toString(item.row().id()));
    }

    private SourceStock told(Item item, @Nullable Long location) {
        fields.sayStockIdNotReadable(item);
        boolean opened = fields.opened(item);
        return new SourceStock(item.entry(), item.product().id(), item.amount(), unit(item),
                item.product().stockUnitId(), location, fields.dueDate(item), opened, fields.openedOn(item, opened),
                fields.date(item, StockDate.PURCHASED_ON), fields.price(item), !fields.isPriceUsable(item.row()),
                fields.store(item), fields.note(item),
                Long.toString(item.row().id()));
    }

    private static long unit(Item item) {
        return Objects.requireNonNull(item.product().unitId(), "checked before");
    }

    // --- What becomes of it -----------------------------------------------------------------------------------------

    private void decide(Map<Item, SourceStock> sources) {
        List<Item> items = List.copyOf(sources.keySet());
        List<StockDecision> decisions = stock.decide(List.copyOf(sources.values()), follow);
        List<Item> withoutWay = new ArrayList<>();
        int tooSmall = 0;
        int equal = 0;
        int planned = 0;
        for (int index = 0; index < items.size(); index++) {
            Item item = items.get(index);
            StockDecision decision = decisions.get(index);
            if (item.entry() != null && decision.kind() != StockDecision.Kind.TOO_SMALL) {
                kept.add(item.entry().id());
            }
            if (item.entry() != null && item.entry().productId() != item.product().id()) { // only under SKIP
                if (!item.entry().closed()) {
                    sayStays(Long.toString(item.row().id()), item.entry(),
                            ImportMessageCode.STOCK_LEFT_OTHER_PRODUCT, ImportArgument.text(item.product().name()));
                }
                skip(1);
                continue;
            }
            boolean wayPlanned = decision.kind() == StockDecision.Kind.NOT_CONVERTIBLE && isWayPlanned(item);
            if (LEFT_OUT.contains(decision.kind()) && !wayPlanned) { // what was said about its values is not true then
                report.nothingChanged(item.ref());
                fields.leftOut(item);
            }
            switch (decision.kind()) {
                case CREATE, CHANGE -> {
                    changes.add(booking(item));
                    changing.add(decision);
                }
                case UNCHANGED -> changes.add(PlannedChange.none(ENTITY, Outcome.UNCHANGED));
                case BOOKED_ON -> {
                    sayKept(item, decision);
                    skip(1);
                }
                case BOOKED_ON_EQUAL -> {
                    equal++;
                    skip(1);
                }
                case LEFT_ALONE -> skip(1);
                case NOT_CONVERTIBLE -> {
                    if (wayPlanned) {
                        planned++;
                    } else {
                        withoutWay.add(item);
                    }
                    leaveOut(item.row());
                }
                case AMOUNT_NOT_STORABLE -> {
                    report.say(item.ref(), ImportMessageCode.STOCK_AMOUNT_NOT_USABLE,
                            ImportArgument.number(item.amount()), ImportArgument.text(item.product().unit()));
                    leaveOut(item.row());
                }
                case TOO_SMALL -> {
                    tooSmall++;
                    skip(1);
                }
            }
            sayTaken(item, decision);
        }
        sayWithoutWay(withoutWay);
        sayCount(ImportMessageCode.STOCK_WAY_PLANNED, planned);
        sayCount(ImportMessageCode.STOCK_AMOUNT_TOO_SMALL, tooSmall);
        sayCount(ImportMessageCode.STOCK_KEPT_EQUAL, equal);
        sayCounts(items, decisions);
    }

    private void sayKept(Item item, StockDecision decision) {
        KnownStock entry = Objects.requireNonNull(item.entry(), "an entry that is kept");
        report.say(item.ref(), decision.changedInSource() ? ImportMessageCode.STOCK_KEPT_CHANGED
                : ImportMessageCode.STOCK_KEPT, ImportArgument.number(entry.amount()),
                ImportArgument.text(entry.unit().name()), ImportArgument.number(item.amount()),
                ImportArgument.text(item.product().unit()));
    }

    private void sayTaken(Item item, StockDecision decision) {
        BigDecimal amount = decision.amount();
        if (amount == null) {
            return;
        }
        if (decision.priceRefused()) {
            fields.sayPriceNotUsable(item);
        }
        if (unit(item) == item.product().stockUnitId() && amount.compareTo(item.amount()) != 0) {
            report.say(item.ref(), ImportMessageCode.STOCK_AMOUNT_ROUNDED, ImportArgument.number(item.amount()),
                    ImportArgument.number(amount));
        }
    }

    private void sayCounts(List<Item> items, List<StockDecision> decisions) {
        int notFreezable = 0;
        int otherNote = 0;
        for (int index = 0; index < items.size(); index++) {
            Item item = items.get(index);
            SourceStock source = decisions.get(index).source();
            Place place = source.locationId() == null ? null : references.locations().get(source.locationId());
            if (decisions.get(index).amount() != null && place != null && place.freezer()
                    && !item.product().freezable()) {
                notFreezable++;
            }
            if (follows(item) && item.entry() != null && !Objects.equals(source.note(), item.entry().note())) {
                otherNote++;
            }
        }
        sayCount(ImportMessageCode.STOCK_NOT_FREEZABLE, notFreezable);
        sayCount(ImportMessageCode.STOCK_NOTE_DIFFERS, otherNote);
        sayCount(ImportMessageCode.STOCK_PRICE_ZERO, fields.withoutPrice());
        sayCount(ImportMessageCode.STOCK_STORE_MISSING, fields.withoutStore());
    }

    private void sayCount(ImportMessageCode code, int number) {
        if (number > 0) {
            report.say(ENTITY, code, ImportArgument.number(number));
        }
    }

    // --- What Grocy no longer has -----------------------------------------------------------------------------------

    private void findGone(List<GrocyStockRow> rows) {
        Map<String, GrocyStockRow> present = rows.stream()
                .collect(Collectors.toMap(row -> Long.toString(row.id()), Function.identity()));
        Set<Long> renewed = changing(StockDecision.Kind.CREATE).stream()
                .map(decision -> decision.source().productId()).collect(Collectors.toSet());
        Map<Long, Integer> unsure = new TreeMap<>();
        known.internalIds().entrySet().stream().sorted(Map.Entry.comparingByValue()).forEach(mapped -> {
            KnownStock entry = entries.get(mapped.getValue());
            if (entry == null || kept.contains(mapped.getValue())) {
                return;
            }
            boolean counted = renewed.contains(entry.productId());
            if (entry.bookedOn()) {
                sayGone(mapped.getKey(), entry, present.get(mapped.getKey()), counted);
            } else if (!entry.closed() && unsureProducts.contains(entry.productId())
                    && !present.containsKey(mapped.getKey())) { // D86: it can be what a row left out has become
                unsure.merge(entry.productId(), 1, Integer::sum);
            } else if (!entry.closed() && follow) {
                gone.add(entry);
                changes.add(PlannedChange.of(ENTITY, Outcome.UPDATED, this::book));
            } else if (!entry.closed() && counted) { // D84: it stays, and what Grocy has now comes beside it
                sayStays(mapped.getKey(), entry, present.containsKey(mapped.getKey())
                        ? ImportMessageCode.STOCK_KEPT_SET_OFF : ImportMessageCode.STOCK_LEFT_REPLACED);
            }
        });
        unsure.forEach(this::sayUnsure);
    }

    private void sayUnsure(long productId, int kept) {
        KnownStock any = entries.values().stream().filter(entry -> entry.productId() == productId).findFirst()
                .orElseThrow();
        OptionalLong number = references.numberOf(productId);
        SourceRef ref = number.isPresent() ? productRef(number.getAsLong())
                : new SourceRef(ImportEntity.PRODUCT, null, any.productName());
        report.say(ref, ImportMessageCode.STOCK_KEPT_UNSURE, ImportArgument.number(kept));
    }

    private List<StockDecision> changing(StockDecision.Kind kind) {
        return changing.stream().filter(decision -> decision.kind() == kind).toList();
    }

    /**
     * One that is used up in GrocMan as well is only worth a word when new stock could be the same.
     *
     * @param row the row it became from, if Grocy still has it: then it is of another product now, or was set off
     * @param renewed whether there is new stock of its product
     */
    private void sayGone(String number, KnownStock entry, @Nullable GrocyStockRow row, boolean renewed) {
        StockedProduct now = row == null ? null : references.products().get(row.product());
        if (now != null && now.id() != entry.productId()) {
            sayStays(number, entry, ImportMessageCode.STOCK_KEPT_OTHER_PRODUCT, ImportArgument.text(now.name()));
        } else if (renewed || !entry.closed()) {
            sayStays(number, entry, row != null ? ImportMessageCode.STOCK_KEPT_SET_OFF
                    : renewed ? ImportMessageCode.STOCK_KEPT_REPLACED : ImportMessageCode.STOCK_KEPT_GONE);
        }
    }

    private void sayStays(String number, KnownStock entry, ImportMessageCode code, ImportArgument... more) {
        List<ImportArgument> arguments = new ArrayList<>(List.of(ImportArgument.number(entry.amount()),
                ImportArgument.text(entry.unit().name())));
        arguments.addAll(List.of(more));
        report.say(new SourceRef(ENTITY, number, entry.productName()), code,
                arguments.toArray(ImportArgument[]::new));
    }

    private void saySums() {
        List<StockDecision> created = changing(StockDecision.Kind.CREATE);
        List<StockDecision> changed = changing(StockDecision.Kind.CHANGE);
        saySum(ImportMessageCode.STOCK_CREATED, created.size(), StockSync.valueAdded(created));
        saySum(ImportMessageCode.STOCK_CHANGED, changed.size(), StockSync.valueAdded(changed));
        saySum(ImportMessageCode.STOCK_CLOSED, gone.size(), StockSync.valueOf(gone));
        if (changing.isEmpty() && gone.isEmpty()) {
            return;
        }
        if (!stock.isKeyOffered()) { // FM-P-6
            report.say(ENTITY, ImportMessageCode.STOCK_WITHOUT_KEY);
        }
        if (known.internalIds().isEmpty()) {
            sayCount(ImportMessageCode.STOCK_THERE_ALREADY, stock.findProductsInStock(created.stream()
                    .map(decision -> decision.source().productId()).collect(Collectors.toSet())).size());
        }
    }

    private void saySum(ImportMessageCode code, int number, BigDecimal value) {
        if (number > 0) {
            report.say(ENTITY, code, ImportArgument.number(number), ImportArgument.number(value),
                    ImportArgument.text(currency));
        }
    }

    // --- Booking ----------------------------------------------------------------------------------------------------

    /** The first change books all of them. */
    private PlannedChange booking(Item item) {
        int position = changing.size();
        return PlannedChange.of(ENTITY, item.entry() == null ? Outcome.CREATED : Outcome.UPDATED, () -> {
            long entry = book().get(position);
            context.origins().note(known.of(item.ref()), ImportSource.GROCY, item.ref(), entry, true);
        });
    }

    private List<Long> book() {
        if (booked == null) {
            booked = stock.book(changing, gone);
        }
        return booked;
    }
}
