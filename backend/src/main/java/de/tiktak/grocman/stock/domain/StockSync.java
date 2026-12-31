package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.domain.TimePrecision;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.ConversionContexts;
import de.tiktak.grocman.masterdata.domain.ConversionQuery;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.Resolution;
import de.tiktak.grocman.masterdata.domain.Store;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.stock.persistence.StockBookingRepository;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The present stock another system brings (FM-IMP-3), in the transaction of the import: many entries at once, booked as
 * one {@code INVENTORY} transaction with the source {@link BookingSource#IMPORT_STOCK}, one row per entry that is
 * created, changed or closed. Nothing is proposed: an entry is exactly what the other system says. An entry on which
 * something was booked in GrocMan since is never touched (D84).
 *
 * <p>A run calls {@link #lock} first, so that what it then finds and decides still holds when it books; a preview only
 * finds and decides.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class StockSync {

    private static final BookingType TYPE = BookingType.INVENTORY;

    private final StockLedger ledger;
    private final StockEntryRepository entries;
    private final StockBookingRepository bookings;
    private final RecordReferences references;
    private final UnitConversionResolver resolver;
    private final BookingHeads heads;
    private final Clock clock;

    StockSync(StockLedger ledger, StockEntryRepository entries, StockBookingRepository bookings,
            RecordReferences references, UnitConversionResolver resolver, BookingHeads heads, Clock clock) {
        this.ledger = ledger;
        this.entries = entries;
        this.bookings = bookings;
        this.references = references;
        this.resolver = resolver;
        this.heads = heads;
        this.clock = clock;
    }

    // --- Reading ----------------------------------------------------------------------------------------------------

    /**
     * Locks the products, those of the entries included, and then the entries until the end of the transaction, each
     * in the order of their ids.
     */
    public void lock(Collection<Long> productIds, Collection<Long> entryIds) {
        Set<Long> all = new HashSet<>(productIds);
        if (!entryIds.isEmpty()) {
            all.addAll(entries.findProductIds(entryIds));
        }
        references.lockProducts(all);
        ledger.lock(entryIds);
    }

    /** The entries by id. */
    public Map<Long, KnownStock> find(Collection<Long> entryIds) {
        if (entryIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> bookedOn = bookings.findBookedOn(entryIds, BookingSource.IMPORT_STOCK, BookingType.REVERSAL);
        Map<Long, SyncedAmount> synced = bookedOn.isEmpty() ? Map.of()
                : bookings.findLastSynced(bookedOn, BookingSource.IMPORT_STOCK).stream()
                        .collect(Collectors.toMap(SyncedAmount::stockEntryId, Function.identity()));
        return entries.findWithReferencesByIdIn(entryIds).stream().collect(Collectors.toMap(StockEntry::getId,
                entry -> known(entry, bookedOn.contains(entry.getId()), synced.get(entry.getId()))));
    }

    private static KnownStock known(StockEntry entry, boolean bookedOn, @Nullable SyncedAmount lastSynced) {
        EntryContent content = entry.getContent();
        Product product = entry.getProduct();
        return new KnownStock(entry.getId(), product.getId(), product.getName(), UnitSummary.of(product.getStockUnit()),
                content.amount(), entry.isClosed(), bookedOn, lastSynced, content.location().getId(),
                content.dueDate(), content.opened(), content.openedOn(), content.purchasedOn(),
                content.pricePerUnit(), content.store() == null ? null : content.store().getId(), entry.getNote());
    }

    /** Those of the products that are in stock. */
    public Set<Long> findProductsInStock(Collection<Long> productIds) {
        return productIds.isEmpty() ? Set.of() : entries.findProductsInStock(productIds);
    }

    /** The products in stock with a due date: they do expire (D35). */
    public Set<Long> findProductsWithDueDate() {
        return entries.findProductsWithDueDate();
    }

    /** FM-P-6: only the shipped key "initial stock" says what the import books; no other one takes its place. */
    public boolean isKeyOffered() {
        return key() != null;
    }

    private @Nullable Long key() {
        return heads.findOffered(TYPE, ShippedKey.INVENTORY_REASON_INITIAL_STOCK).orElse(null);
    }

    // --- Deciding ---------------------------------------------------------------------------------------------------

    /** An amount of the other system and the unit GrocMan needs it in. */
    private record Asked(SourceStock source, BigDecimal amount, long unitId) {

        /**
         * Many times as much: the resolver refuses what is rounded to 0 as it refuses what is too large, but only the
         * former converts then.
         */
        Asked enlarged() {
            return new Asked(source, amount.movePointRight(EntryContent.AMOUNT_SCALE), unitId);
        }

        Asked inPresentUnit() {
            return source.entry() == null ? this : new Asked(source, amount, source.entry().unit().id());
        }

        /** {@code null} where it does not convert. */
        @Nullable BigDecimal amount(@Nullable Resolution converted) {
            return source.unitId() == unitId ? stored(amount)
                    : converted instanceof Resolution.Resolved resolved ? resolved.result().result() : null;
        }
    }

    /**
     * Decides what becomes of what the other system says; books nothing.
     *
     * @param follow whether entries that are there already follow the other system
     * @return in the order of {@code stock}
     */
    public List<StockDecision> decide(List<SourceStock> stock, boolean follow) {
        List<Asked> asked = stock.stream().map(source -> new Asked(source, source.amount(),
                unitNeeded(source))).toList();
        List<@Nullable Resolution> converted = convert(asked);
        List<Integer> outOfRange = IntStream.range(0, asked.size())
                .filter(index -> converted.get(index) instanceof Resolution.OutOfRange).boxed().toList();
        List<@Nullable Resolution> enlarged = convert(outOfRange.stream().map(index -> asked.get(index).enlarged())
                .toList());
        List<@Nullable Resolution> present = isAnyRestated(stock)
                ? convert(asked.stream().map(Asked::inPresentUnit).toList()) : converted;
        List<StockDecision> decisions = new ArrayList<>();
        for (int index = 0; index < stock.size(); index++) {
            int position = outOfRange.indexOf(index);
            KnownStock entry = stock.get(index).entry();
            boolean tooSmall = position >= 0 && (entry == null || follow && !entry.bookedOn())
                    && enlarged.get(position) instanceof Resolution.Resolved;
            decisions.add(tooSmall ? StockDecision.without(StockDecision.Kind.TOO_SMALL, stock.get(index), false)
                    : entry != null && entry.bookedOn() ? kept(entry, asked.get(index), converted.get(index),
                            asked.get(index).inPresentUnit().amount(present.get(index)), stock.get(index))
                    : decide(asked.get(index), converted.get(index), follow));
        }
        return decisions;
    }

    /** Whether an entry has another stock unit than when its amount was last imported (FM-U-6). */
    private static boolean isAnyRestated(List<SourceStock> stock) {
        return stock.stream().map(SourceStock::entry).anyMatch(entry -> entry != null && entry.lastSynced() != null
                && entry.lastSynced().unitId() != entry.unit().id());
    }

    /**
     * @param converted to the unit of the last import: without a way nobody can say whether the amount has changed;
     *     one that is too small or too large there certainly has
     * @param present the same in the stock unit of now
     */
    private static StockDecision kept(KnownStock entry, Asked asked, @Nullable Resolution converted,
            @Nullable BigDecimal present, SourceStock source) {
        if (present != null && present.compareTo(entry.amount()) == 0) {
            return StockDecision.without(StockDecision.Kind.BOOKED_ON_EQUAL, source, false);
        }
        BigDecimal comparable = asked.amount(converted);
        return StockDecision.without(StockDecision.Kind.BOOKED_ON, source, converted instanceof Resolution.OutOfRange
                || comparable != null && entry.lastSynced() != null
                        && comparable.compareTo(entry.lastSynced().amount()) != 0);
    }

    /** For an entry that is kept, the unit its amount was last imported in; it is only compared. */
    private static long unitNeeded(SourceStock source) {
        KnownStock entry = source.entry();
        if (entry == null) {
            return source.stockUnitId();
        }
        return entry.lastSynced() != null ? entry.lastSynced().unitId() : entry.unit().id();
    }

    /** {@code null} where the unit is the right one already, or is not there yet (in a preview). */
    private List<@Nullable Resolution> convert(List<Asked> asked) {
        List<Asked> other = asked.stream().filter(next -> next.source().unitId() != next.unitId()
                && next.source().unitId() > 0 && next.unitId() > 0 && next.source().productId() > 0).toList();
        if (other.isEmpty()) {
            return new ArrayList<>(Collections.nCopies(asked.size(), null));
        }
        Map<Long, Product> products = references.findProducts(other.stream()
                .map(next -> next.source().productId()).collect(Collectors.toSet()));
        List<Resolution> resolutions = resolver.tryResolveEach(other.stream()
                        .map(next -> new ConversionQuery(next.amount(), next.source().unitId(), next.unitId()))
                        .toList(),
                other.stream().map(next -> ConversionContexts.withBarcode(
                        products.get(next.source().productId()), null)).toList());
        Map<SourceStock, Resolution> bySource = new IdentityHashMap<>();
        for (int index = 0; index < other.size(); index++) {
            bySource.put(other.get(index).source(), resolutions.get(index));
        }
        List<@Nullable Resolution> all = new ArrayList<>();
        asked.forEach(next -> all.add(bySource.get(next.source())));
        return all;
    }

    private static StockDecision decide(Asked asked, @Nullable Resolution converted, boolean follow) {
        SourceStock source = asked.source();
        KnownStock entry = source.entry();
        BigDecimal amount = asked.amount(converted);
        if (entry != null && !follow) {
            return StockDecision.without(StockDecision.Kind.LEFT_ALONE, source, false);
        }
        if (amount == null && source.unitId() == source.stockUnitId()) {
            // A preview: the import gives the product this unit first, and the entry with it (FM-U-6).
            return priced(source, stored(source.amount())).as(StockDecision.Kind.CHANGE);
        }
        if (amount == null) {
            return StockDecision.without(converted instanceof Resolution.OutOfRange
                    ? StockDecision.Kind.AMOUNT_NOT_STORABLE : StockDecision.Kind.NOT_CONVERTIBLE, source, false);
        }
        if (amount.signum() == 0 || !EntryContent.isStorable(amount)) {
            return StockDecision.without(amount.signum() == 0 ? StockDecision.Kind.TOO_SMALL
                    : StockDecision.Kind.AMOUNT_NOT_STORABLE, source, false);
        }
        StockDecision decision = priced(source, amount);
        return entry == null ? decision : decision.as(isSame(decision, entry) ? StockDecision.Kind.UNCHANGED
                : StockDecision.Kind.CHANGE);
    }

    private static BigDecimal stored(BigDecimal amount) {
        return amount.setScale(EntryContent.AMOUNT_SCALE, RoundingMode.HALF_UP);
    }

    /** A new entry with this amount; in another unit it is worth the same (FM-U-6). */
    private static StockDecision priced(SourceStock source, BigDecimal amount) {
        BigDecimal present = source.entry() == null ? null : source.entry().pricePerUnit();
        if (source.pricePerUnitUnreadable()) {
            return new StockDecision(StockDecision.Kind.CREATE, source, amount, present, false, false);
        }
        BigDecimal price = source.unitId() == source.stockUnitId() ? EntryPrice.stored(source.pricePerUnit())
                : EntryPrice.ofResult(source.pricePerUnit(), source.amount(), amount);
        boolean refused = !EntryPrice.isStorable(price);
        return new StockDecision(StockDecision.Kind.CREATE, source, amount, refused ? present : price, refused, false);
    }

    /** Container type, tare and note are the user's once the entry is there (D84). */
    private static boolean isSame(StockDecision said, KnownStock entry) {
        SourceStock source = said.source();
        return said.amount().compareTo(entry.amount()) == 0
                && (source.locationId() == null || source.locationId() == entry.locationId())
                && Objects.equals(source.dueDate(), entry.dueDate())
                && Objects.equals(source.purchasedOn(), entry.purchasedOn())
                && source.opened() == entry.opened() && Objects.equals(source.openedOn(), entry.openedOn())
                && Objects.equals(source.storeId(), entry.storeId())
                && Objects.equals(said.pricePerUnit(), entry.pricePerUnit());
    }

    // --- Values -----------------------------------------------------------------------------------------------------

    /** What the decisions add to the value of the stock; what has no price adds nothing. */
    public static BigDecimal valueAdded(Collection<StockDecision> decisions) {
        BigDecimal value = BigDecimal.ZERO;
        for (StockDecision decision : decisions) {
            KnownStock entry = decision.source().entry();
            value = value.add(value(decision.pricePerUnit(), decision.amount()))
                    .subtract(entry == null ? BigDecimal.ZERO : value(entry.pricePerUnit(), entry.amount()));
        }
        return Objects.requireNonNull(EntryPrice.shown(value));
    }

    /** What the entries are worth. */
    public static BigDecimal valueOf(Collection<KnownStock> stock) {
        return Objects.requireNonNull(EntryPrice.shown(stock.stream()
                .map(entry -> value(entry.pricePerUnit(), entry.amount())).reduce(BigDecimal.ZERO, BigDecimal::add)));
    }

    private static BigDecimal value(@Nullable BigDecimal pricePerUnit, @Nullable BigDecimal amount) {
        return pricePerUnit == null || amount == null ? BigDecimal.ZERO : EntryPrice.unrounded(pricePerUnit, amount);
    }

    // --- Booking ----------------------------------------------------------------------------------------------------

    /**
     * Books the decisions in one transaction; the products and entries were locked with {@link #lock} before anything
     * was decided.
     *
     * @param decided what is created or changed
     * @param gone entries the other system no longer has: they are closed
     * @return the ids of the entries in the order of {@code decided}
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} when a record they refer to was deleted meanwhile
     */
    public List<Long> book(List<StockDecision> decided, Collection<KnownStock> gone) {
        Records records = records(decided, gone);
        List<EntryChange> changes = new ArrayList<>();
        decided.forEach(decision -> changes.add(change(decision, records)));
        gone.forEach(entry -> {
            StockEntry closing = records.entry(entry.id());
            changes.add(new EntryChange.Change(closing, closing.getContent().withAmount(BigDecimal.ZERO), null));
        });
        BookedTransaction booked = ledger.book(new TransactionDraft(TYPE, key(),
                TimePrecision.toStored(clock.instant()), BookingSource.IMPORT_STOCK, null, null, null), changes);
        return booked.rows().subList(0, decided.size()).stream().map(row -> row.getStockEntry().getId()).toList();
    }

    /** What the changes refer to, read together. */
    private record Records(Map<Long, StockEntry> entries, Map<Long, Product> products, Map<Long, Location> locations,
            Map<Long, Store> stores) {

        StockEntry entry(long id) {
            return found(entries, id);
        }

        /** A record that was there when the import was decided. */
        static <T> T found(Map<Long, T> records, @Nullable Long id) {
            T record = id == null ? null : records.get(id);
            if (record == null) {
                throw new ConflictException(ErrorCodes.CONCURRENT_MODIFICATION);
            }
            return record;
        }
    }

    private Records records(List<StockDecision> decided, Collection<KnownStock> gone) {
        List<SourceStock> sources = decided.stream().map(StockDecision::source).toList();
        Set<Long> known = sources.stream().map(SourceStock::entry).filter(Objects::nonNull).map(KnownStock::id)
                .collect(Collectors.toSet());
        gone.forEach(entry -> known.add(entry.id()));
        Map<Long, Product> products = references.lockProducts(sources.stream()
                .filter(source -> source.entry() == null).map(SourceStock::productId).collect(Collectors.toSet()));
        return new Records(byId(ledger.lock(known)), products,
                byId(entries.findLocations(ids(sources, SourceStock::locationId))),
                byId(entries.findStores(ids(sources, SourceStock::storeId))));
    }

    private static Set<Long> ids(List<SourceStock> sources, Function<SourceStock, @Nullable Long> id) {
        return sources.stream().map(id).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    private static <T extends BaseEntity> Map<Long, T> byId(List<T> found) {
        return found.stream().collect(Collectors.toMap(BaseEntity::getId, Function.identity()));
    }

    private static EntryChange change(StockDecision decision, Records records) {
        SourceStock source = decision.source();
        Location location = Records.found(records.locations(), source.locationId());
        Store store = source.storeId() == null ? null : Records.found(records.stores(), source.storeId());
        BigDecimal amount = Objects.requireNonNull(decision.amount(), "something is booked");
        if (source.entry() == null) {
            return new EntryChange.Create(new NewStockEntry(Records.found(records.products(), source.productId()),
                    new EntryContent(amount, null, location, source.dueDate(), null, source.purchasedOn(),
                            decision.pricePerUnit(), source.opened(), source.openedOn(), null, null, null, store,
                            null), source.note(), source.externalRef()), null, null);
        }
        StockEntry entry = records.entry(source.entry().id());
        EntryContent now = entry.getContent();
        return new EntryChange.Change(entry, new EntryContent(amount, now.state(), location, source.dueDate(),
                now.chillFrom(), source.purchasedOn(), decision.pricePerUnit(), source.opened(), source.openedOn(),
                now.frozenOn(), now.containerType(), now.tareWeight(), store, now.productBarcodeId()), null);
    }
}
