package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.TimePrecision;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.SortAliases;
import de.tiktak.grocman.stock.persistence.StockBookingRepository;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import de.tiktak.grocman.stock.persistence.StockEntrySpecifications;
import de.tiktak.grocman.stock.persistence.StockTransactionRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads stock entries and transactions (API-STOCK). */
@Service
public class StockQueries {

    /** The sort properties of the API that are named otherwise in the entity; names sort by comparison key. */
    private static final Map<String, String> SORT_ALIASES = Map.of("product", "product.normalizedName",
            "state", "content.state.normalizedName", "location", "content.location.normalizedName",
            "amount", "content.amount", "dueDate", "content.dueDate", "chillFrom", "content.chillFrom",
            "purchasedOn", "content.purchasedOn", "containerType", "content.containerType.normalizedName",
            "tareWeight", "content.tareWeight", "opened", "content.opened");
    private static final String DUE_TO_FIELD = "dueTo";

    private final StockEntryRepository entries;
    private final StockTransactionRepository transactions;
    private final StockBookingRepository bookings;
    private final StockViews views;

    StockQueries(StockEntryRepository entries, StockTransactionRepository transactions,
            StockBookingRepository bookings, StockViews views) {
        this.entries = entries;
        this.transactions = transactions;
        this.bookings = bookings;
        this.views = views;
    }

    /**
     * Entries without a value of the sort property come last, such as those that never expire.
     *
     * @throws ValidationException 400 {@code INVALID} for a day no database can store, {@code PERIOD_REVERSED} on
     *     {@code dueTo}
     */
    @Transactional(readOnly = true)
    public Page<StockEntryView> entries(StockEntryFilter filter, Pageable pageable) {
        requirePeriod(filter);
        Page<StockEntry> page = entries.findAll(StockEntrySpecifications.matching(filter),
                SortAliases.replaceNullsLast(pageable, SORT_ALIASES));
        return new PageImpl<>(views.entries(page.getContent()), pageable, page.getTotalElements());
    }

    private static void requirePeriod(StockEntryFilter filter) {
        LocalDate from = TimePrecision.requireStorable("dueFrom", filter.dueFrom());
        LocalDate to = TimePrecision.requireStorable(DUE_TO_FIELD, filter.dueTo());
        if (from != null && to != null && to.isBefore(from)) {
            throw new ValidationException(new FieldViolation(DUE_TO_FIELD, ErrorCodes.FIELD_PERIOD_REVERSED));
        }
    }

    /** @throws NotFoundException 404 when there is no such entry */
    @Transactional(readOnly = true)
    public StockEntryView entry(long id) {
        return views.entries(List.of(entries.findWithReferencesById(id).orElseThrow(StockQueries::notFound)))
                .getFirst();
    }

    /** @throws NotFoundException 404 when there is no such transaction */
    @Transactional(readOnly = true)
    public StockTransactionView transaction(long id) {
        StockTransaction transaction = transactions.findById(id).orElseThrow(StockQueries::notFound);
        return views.transaction(new BookedTransaction(transaction, bookings.findByTransaction(id)));
    }

    private static NotFoundException notFound() {
        return new NotFoundException(ErrorCodes.NOT_FOUND);
    }
}
