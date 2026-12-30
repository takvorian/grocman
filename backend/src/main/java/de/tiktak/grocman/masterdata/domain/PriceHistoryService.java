package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.TimePrecision;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.persistence.ProductPriceRepository;
import de.tiktak.grocman.masterdata.persistence.ProductPriceSpecifications;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import de.tiktak.grocman.setting.domain.SettingsService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads prices: the history of a product with its key figures (FM-PR-6) and the last price (FM-PR-5) for other modules.
 * Excluded entries are shown but never count (FM-PR-4); dishes have no prices (FM-PR-8).
 */
@Service
public class PriceHistoryService {

    static final String FROM_FIELD = "from";
    static final String TO_FIELD = "to";
    static final String UNIT_FIELD = "unit";

    private final ProductPriceRepository prices;
    private final ProductRepository products;
    private final UnitRepository units;
    private final UnitService unitService;
    private final PriceConversions conversions;
    private final SettingsService settings;
    private final InstallationCalendar calendar;
    private final ReadablePriceUnits readableUnits;

    PriceHistoryService(ProductPriceRepository prices, ProductRepository products, UnitRepository units,
            UnitService unitService, PriceConversions conversions, SettingsService settings,
            InstallationCalendar calendar, ReadablePriceUnits readableUnits) {
        this.prices = prices;
        this.products = products;
        this.units = units;
        this.unitService = unitService;
        this.conversions = conversions;
        this.settings = settings;
        this.calendar = calendar;
        this.readableUnits = readableUnits;
    }

    /** The first and the last day; {@code null}: no limit. */
    private record Period(@Nullable LocalDate from, @Nullable LocalDate to) {
    }

    /**
     * The price history of a product, active or not.
     *
     * @throws NotFoundException 404 when the product does not exist
     * @throws ValidationException 400 {@code INVALID} for a day no database can store, {@code PERIOD_REVERSED} on
     *     {@value #TO_FIELD}, {@code UNIT_UNKNOWN} on {@value #UNIT_FIELD}
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code CONVERSION_NOT_FOUND} when the present
     *     stock unit does not convert into the unit asked for (FM-U-4)
     */
    @Transactional(readOnly = true)
    public PriceHistory history(long productId, PriceHistoryQuery query) {
        Product product = NamedRecords.find(products, productId);
        Period period = period(query);
        Unit unit = unit(product, query.unit());
        List<ProductPrice> found = find(product, period, query.storeId());
        List<Optional<ConvertedPrice>> converted = conversions.convert(found, price -> unit.getId());
        return new PriceHistory(period.from(), period.to(), UnitSummary.of(unit), entries(found, converted),
                PriceStatistics.of(counted(found, converted)).orElse(null));
    }

    /**
     * The same history with its prices in a unit they can be read in ({@link ReadablePriceUnits}), calculated anew and
     * not from rounded prices: {@code history} itself when it is in one already.
     *
     * @param query what {@code history} was read with
     */
    @Transactional(readOnly = true)
    public PriceHistory readable(long productId, PriceHistoryQuery query, PriceHistory history) {
        return readableUnits.largerFor(history).map(unit -> history(productId, new PriceHistoryQuery(query.from(),
                query.to(), query.storeId(), Long.toString(unit.getId())))).orElse(history);
    }

    private List<ProductPrice> find(Product product, Period period, @Nullable Long storeId) {
        if (product.getKind() == ProductKind.DISH) {
            return List.of();
        }
        return prices.findAll(ProductPriceSpecifications.matching(product.getId(), period.from(), period.to(),
                storeId)).stream().sorted(ProductPrice.CHRONOLOGICAL).toList();
    }

    /** FM-PR-4, FM-PR-6: outliers and prices of units that cannot be compared count for no key figure. */
    private static List<Quotient> counted(List<ProductPrice> found, List<Optional<ConvertedPrice>> converted) {
        return IntStream.range(0, found.size()).filter(index -> !found.get(index).isExcluded())
                .mapToObj(converted::get).flatMap(Optional::stream).map(ConvertedPrice::exact).toList();
    }

    private static List<PriceHistory.Entry> entries(List<ProductPrice> found,
            List<Optional<ConvertedPrice>> converted) {
        List<PriceHistory.Entry> entries = new ArrayList<>();
        for (int index = 0; index < found.size(); index++) {
            entries.add(new PriceHistory.Entry(ProductPriceView.of(found.get(index)),
                    converted.get(index).map(ConvertedPrice::perUnit).orElse(null)));
        }
        return entries;
    }

    /** Days are inclusive; "today" is the day of the installation (Q-NF-5). */
    private Period period(PriceHistoryQuery query) {
        LocalDate from = TimePrecision.requireStorable(FROM_FIELD, query.from());
        LocalDate to = TimePrecision.requireStorable(TO_FIELD, query.to());
        if (from == null && to == null) {
            return new Period(settings.value(PriceSettings.HISTORY_PERIOD).firstDay(calendar.today()), null);
        }
        if (from != null && to != null && to.isBefore(from)) {
            throw new ValidationException(new FieldViolation(TO_FIELD, ErrorCodes.FIELD_PERIOD_REVERSED));
        }
        return new Period(from, to);
    }

    private Unit unit(Product product, @Nullable String named) {
        if (named == null) {
            return product.getStockUnit();
        }
        Unit unit = units.getReferenceById(unitService.requireReferenced(new UnitReference(UNIT_FIELD, named)).id());
        conversions.requireConvertible(product, unit);
        return unit;
    }

    /**
     * The last price of a product per present stock unit (FM-PR-5); of several on the same day the one recorded last.
     * What counts is described at {@link #lastPrices}.
     *
     * @param storeId only prices of this store; {@code null}: of any store or none
     * @return empty for an unknown product, a dish and a product without a price that counts
     */
    @Transactional(readOnly = true)
    public Optional<LastPrice> lastPrice(long productId, @Nullable Long storeId) {
        return Optional.ofNullable(lastPrices(List.of(productId), storeId).get(productId));
    }

    /**
     * The last prices of many products, with the same number of queries however many. A price recorded in an earlier
     * stock unit is converted; one that cannot be converted, or only to a price too small or too large, is passed over
     * for the one before, as in the key figures of the history. Only for products with such a price every entry is
     * read.
     *
     * @return by product id; products without a price that counts are missing
     */
    @Transactional(readOnly = true)
    public Map<Long, LastPrice> lastPrices(Collection<Long> productIds, @Nullable Long storeId) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        LastPrices<Long> latest = lastOf(latestPerUnit(productIds, storeId), PriceHistoryService::productId);
        if (latest.passedOver().isEmpty()) {
            return latest.found();
        }
        Map<Long, LastPrice> last = new HashMap<>(latest.found());
        last.putAll(lastOf(prices.findCounting(latest.passedOver(), storeId), PriceHistoryService::productId)
                .found());
        return last;
    }

    /**
     * The last prices of many products at each of these stores, by the rules of {@link #lastPrices} and with the same
     * number of queries however many products and stores.
     *
     * @return products without a price that counts at a store are missing there
     */
    @Transactional(readOnly = true)
    public Map<StoreProduct, LastPrice> lastPricesAtStores(Collection<Long> productIds, Collection<Long> storeIds) {
        if (productIds.isEmpty() || storeIds.isEmpty()) {
            return Map.of();
        }
        return withEarlier(latestAtStores(productIds, storeIds), PriceHistoryService::storeProduct);
    }

    /**
     * The last prices of many barcodes at each of these stores: prices recorded with the barcode, whoever recorded
     * them. Otherwise like {@link #lastPricesAtStores}.
     */
    @Transactional(readOnly = true)
    public Map<StoreBarcode, LastPrice> lastPricesOfBarcodes(Collection<Long> barcodeIds, Collection<Long> storeIds) {
        if (barcodeIds.isEmpty() || storeIds.isEmpty()) {
            return Map.of();
        }
        return withEarlier(latestOfBarcodes(barcodeIds, storeIds), PriceHistoryService::storeBarcode);
    }

    /**
     * The last price by each key; every price of a product is read only where its latest cannot be converted.
     *
     * @param keyOf {@code null} for a price without the key
     */
    private <K> Map<K, LastPrice> withEarlier(List<ProductPrice> candidates,
            Function<ProductPrice, @Nullable K> keyOf) {
        LastPrices<K> latest = lastOf(candidates, keyOf);
        if (latest.passedOver().isEmpty()) {
            return latest.found();
        }
        Set<Long> products = candidates.stream().filter(price -> latest.passedOver().contains(keyOf.apply(price)))
                .map(PriceHistoryService::productId).collect(Collectors.toSet());
        Map<K, LastPrice> last = new HashMap<>(latest.found());
        last.putAll(lastOf(prices.findCounting(products, null).stream()
                .filter(price -> latest.passedOver().contains(keyOf.apply(price))).toList(), keyOf).found());
        return last;
    }

    private List<ProductPrice> latestOfBarcodes(Collection<Long> barcodeIds, Collection<Long> storeIds) {
        Set<StoreBarcodeDay> days = new HashSet<>(prices.findLatestDaysOfBarcodesAtStores(barcodeIds, storeIds));
        return days.isEmpty() ? List.of() : prices.findOfBarcodesAtStoresOnDays(barcodeIds, storeIds,
                days.stream().map(StoreBarcodeDay::date).collect(Collectors.toSet())).stream()
                .filter(price -> days.contains(new StoreBarcodeDay(price.getProductBarcode().getId(),
                        price.getStore().getId(), price.getUnit().getId(), price.getPriceDate()))).toList();
    }

    private List<ProductPrice> latestAtStores(Collection<Long> productIds, Collection<Long> storeIds) {
        Set<StorePriceDay> days = new HashSet<>(prices.findLatestDaysAtStores(productIds, storeIds));
        return days.isEmpty() ? List.of() : prices.findAtStoresOnDays(productIds, storeIds,
                days.stream().map(StorePriceDay::date).collect(Collectors.toSet())).stream()
                .filter(price -> days.contains(new StorePriceDay(productId(price), price.getStore().getId(),
                        price.getUnit().getId(), price.getPriceDate()))).toList();
    }

    private static long productId(ProductPrice price) {
        return price.getProduct().getId();
    }

    private static @Nullable StoreProduct storeProduct(ProductPrice price) {
        return price.getStore() == null ? null : new StoreProduct(price.getStore().getId(), productId(price));
    }

    private static @Nullable StoreBarcode storeBarcode(ProductPrice price) {
        return price.getStore() == null || price.getProductBarcode() == null ? null
                : new StoreBarcode(price.getStore().getId(), price.getProductBarcode().getId());
    }

    /**
     * The last price of every product, or of every product at a store.
     *
     * @param passedOver those whose latest price could not be converted
     */
    private record LastPrices<K>(Map<K, LastPrice> found, Set<K> passedOver) {
    }

    private <K> LastPrices<K> lastOf(List<ProductPrice> candidates, Function<ProductPrice, K> keyOf) {
        List<ProductPrice> oldestFirst = candidates.stream().sorted(ProductPrice.CHRONOLOGICAL).toList();
        List<Optional<ConvertedPrice>> converted = conversions.convert(oldestFirst,
                price -> price.getProduct().getStockUnit().getId());
        Map<K, LastPrice> found = new HashMap<>();
        Set<K> passedOver = new HashSet<>();
        for (int index = 0; index < oldestFirst.size(); index++) {
            ProductPrice price = oldestFirst.get(index);
            K key = keyOf.apply(price);
            Optional<LastPrice> last = converted.get(index).map(perUnit -> lastPrice(price, perUnit));
            if (last.isPresent()) {
                found.put(key, last.get());
                passedOver.remove(key);
            } else {
                passedOver.add(key);
            }
        }
        return new LastPrices<>(found, passedOver);
    }

    /** The latest price per product and unit it was recorded in: first the day, then the last one of that day. */
    private List<ProductPrice> latestPerUnit(Collection<Long> productIds, @Nullable Long storeId) {
        Set<PriceDay> days = new HashSet<>(prices.findLatestDays(productIds, storeId));
        if (days.isEmpty()) {
            return List.of();
        }
        Set<LocalDate> dates = days.stream().map(PriceDay::date).collect(Collectors.toSet());
        return prices.findWithReferences(prices.findLastOfDays(productIds, dates, storeId).stream()
                .filter(latest -> days.contains(latest.day())).map(LatestPrice::priceId).toList());
    }

    private static LastPrice lastPrice(ProductPrice price, ConvertedPrice converted) {
        Store store = price.getStore();
        return new LastPrice(price.getId(), price.getPriceDate(), store == null ? null : RecordRef.of(store),
                price.getPackPrice(), price.getPackAmount(), UnitSummary.of(price.getPackUnit()), converted.perUnit(),
                UnitSummary.of(price.getProduct().getStockUnit()), converted.content(), price.isDiscounted());
    }
}
