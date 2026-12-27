package de.tiktak.grocman.stock.persistence;

import de.tiktak.grocman.stock.domain.JournalFilter;
import de.tiktak.grocman.stock.domain.JournalSum;
import java.util.List;
import org.springframework.data.domain.Sort;

/** The queries of the journal over booking rows and their transactions (FM-BK-18). */
public interface StockJournal {

    /** Sort property: the time of the booking (FM-BK-5). */
    String OCCURRED_AT = "occurredAt";
    /** Sort property: the time it was recorded. */
    String CREATED_AT = "createdAt";
    String TYPE = "type";
    String SOURCE = "source";
    String AMOUNT = "amount";
    /** Sort property: the product, by the comparison key of its name. */
    String PRODUCT = "product";
    /** Sort property: the location after the booking, by the comparison key of its name. */
    String LOCATION = "location";
    String ID = "id";

    /**
     * The ids of the rows of one page. Only ids: the database sorts narrow rows, and the caller reads what a page shows
     * with one more query.
     *
     * @param sort by the properties above
     */
    List<Long> findRowIds(JournalFilter filter, Sort sort, long offset, int limit);

    long countRows(JournalFilter filter);

    /**
     * What counts as receipt, consumption and spoilage, by booking type and stock unit; rows of reversed transactions
     * and of reversals count nowhere.
     */
    List<JournalSum> sumRows(JournalFilter filter);
}
