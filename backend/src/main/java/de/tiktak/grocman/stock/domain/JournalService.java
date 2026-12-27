package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.TimePrecision;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.key.domain.BookingType;
import de.tiktak.grocman.masterdata.domain.Unit;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.masterdata.domain.UsageCount;
import de.tiktak.grocman.stock.persistence.StockBookingRepository;
import de.tiktak.grocman.stock.persistence.StockTransactionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the journal: everything booked, row by row, and its sums (FM-BK-18). */
@Service
public class JournalService {

    static final String FROM_FIELD = "from";
    static final String BEFORE_FIELD = "before";
    private static final Set<BookingType> CONSUMPTION = Set.of(BookingType.CONSUME);
    private static final Set<BookingType> SPOILAGE = Set.of(BookingType.SPOIL);
    /**
     * What came into the stock: bought, cooked or found. Setting the amount of an entry right moves nothing, up or
     * down, so {@link StockBookingRepository#sumRows} leaves it out.
     */
    private static final Set<BookingType> RECEIPTS = Set.of(BookingType.PURCHASE, BookingType.PRODUCE,
            BookingType.INVENTORY);

    private final StockBookingRepository bookings;
    private final StockTransactionRepository transactions;
    private final StockViews views;

    JournalService(StockBookingRepository bookings, StockTransactionRepository transactions, StockViews views) {
        this.bookings = bookings;
        this.transactions = transactions;
        this.views = views;
    }

    /**
     * One page of the journal.
     *
     * @throws ValidationException 400 {@code INVALID} for a moment no database can store, {@code PERIOD_REVERSED} on
     *     {@value #BEFORE_FIELD}
     */
    @Transactional(readOnly = true)
    public Page<JournalRow> rows(JournalFilter filter, Pageable pageable) {
        JournalFilter checked = checked(filter);
        List<StockTransactionView> page = read(bookings.findRowIds(checked, pageable.getSort(), pageable.getOffset(),
                pageable.getPageSize()));
        return new PageImpl<>(withFacts(page), pageable, bookings.countRows(checked));
    }

    /**
     * The sums over everything the filter finds. A reversed booking counts as if it had never been made: neither it nor
     * its reversal is in a sum, whether or not both lie in the period.
     *
     * @throws ValidationException as for {@link #rows}
     */
    @Transactional(readOnly = true)
    public JournalTotals totals(JournalFilter filter) {
        List<JournalSum> sums = bookings.sumRows(checked(filter));
        Map<Long, UnitSummary> units = sums.isEmpty() ? Map.of()
                : bookings.findUnits(sums.stream().map(JournalSum::unitId).collect(Collectors.toSet())).stream()
                        .collect(Collectors.toMap(Unit::getId, UnitSummary::of));
        return new JournalTotals(total(sums, RECEIPTS, units), total(sums, CONSUMPTION, units),
                total(sums, SPOILAGE, units));
    }

    /** The ids of the rows the filter finds, at most {@code limit}; for {@link #read}. */
    List<Long> find(JournalFilter filter, Sort sort, int limit) {
        return bookings.findRowIds(checked(filter), sort, 0, limit);
    }

    /** The rows with these ids in their order, each with its transaction; as many queries for many as for few. */
    List<StockTransactionView> read(List<Long> rowIds) {
        if (rowIds.isEmpty()) {
            return List.of();
        }
        Map<Long, StockBooking> found = bookings.findJournalRows(rowIds).stream()
                .collect(Collectors.toMap(StockBooking::getId, Function.identity()));
        return views.transactions(rowIds.stream().map(found::get)
                .map(row -> new BookedTransaction(row.getTransaction(), List.of(row))).toList());
    }

    private static JournalFilter checked(JournalFilter filter) {
        Instant from = TimePrecision.toStored(FROM_FIELD, filter.from());
        Instant before = TimePrecision.toStored(BEFORE_FIELD, filter.before());
        if (from != null && before != null && before.isBefore(from)) {
            throw new ValidationException(new FieldViolation(BEFORE_FIELD, ErrorCodes.FIELD_PERIOD_REVERSED));
        }
        return filter.withPeriod(from, before);
    }

    /** What the page shows about the transactions of its rows, one query each. */
    private List<JournalRow> withFacts(List<StockTransactionView> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Set<Long> ids = rows.stream().map(StockTransactionView::id).collect(Collectors.toSet());
        Map<Long, Long> counts = bookings.countByTransactions(ids).stream()
                .collect(Collectors.toMap(UsageCount::id, UsageCount::count));
        Set<Long> blocked = bookings.findBlockedTransactions(ids, BookingType.REVERSAL);
        Map<Long, Instant> reversals = transactions.findAllById(rows.stream()
                        .map(StockTransactionView::reversedByTransactionId).filter(Objects::nonNull)
                        .collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(StockTransaction::getId, StockTransaction::getOccurredAt));
        return rows.stream().map(row -> new JournalRow(row, counts.get(row.id()),
                row.reversedByTransactionId() == null ? null : reversals.get(row.reversedByTransactionId()),
                row.type() != BookingType.REVERSAL && row.reversedByTransactionId() == null
                        && !blocked.contains(row.id()))).toList();
    }

    private static JournalTotals.Total total(List<JournalSum> sums, Collection<BookingType> types,
            Map<Long, UnitSummary> units) {
        List<JournalSum> counted = sums.stream().filter(sum -> types.contains(sum.type())).toList();
        Map<Long, BigDecimal> byUnit = counted.stream().collect(Collectors.groupingBy(JournalSum::unitId,
                Collectors.reducing(BigDecimal.ZERO, JournalSum::amount, BigDecimal::add)));
        BigDecimal value = counted.stream().map(JournalSum::value).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new JournalTotals.Total(byUnit.entrySet().stream()
                .map(sum -> new JournalTotals.UnitAmount(sum.getValue().abs(), units.get(sum.getKey())))
                .sorted(Comparator.comparing((JournalTotals.UnitAmount sum) -> sum.unit().name())
                        .thenComparing(sum -> sum.unit().id())).toList(),
                EntryPrice.shown(value.abs()), counted.stream().mapToLong(sum -> sum.rows() - sum.priced()).sum());
    }
}
