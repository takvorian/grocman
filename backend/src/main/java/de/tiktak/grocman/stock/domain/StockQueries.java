package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.masterdata.domain.SortAliases;
import de.tiktak.grocman.stock.persistence.StockBookingRepository;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import de.tiktak.grocman.stock.persistence.StockEntrySpecifications;
import de.tiktak.grocman.stock.persistence.StockTransactionRepository;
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
            "purchasedOn", "content.purchasedOn");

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

    /** Entries without a value of the sort property come last, such as those that never expire. */
    @Transactional(readOnly = true)
    public Page<StockEntryView> entries(StockEntryFilter filter, Pageable pageable) {
        Page<StockEntry> page = entries.findAll(StockEntrySpecifications.matching(filter),
                SortAliases.replaceNullsLast(pageable, SORT_ALIASES));
        return new PageImpl<>(views.entries(page.getContent()), pageable, page.getTotalElements());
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
