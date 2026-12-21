package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.OrderedRecord;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.NoRepositoryBean;

/** A {@link NamedRecordRepository} of records with a position. */
@NoRepositoryBean
public interface OrderedRecordRepository<T extends OrderedRecord> extends NamedRecordRepository<T> {

    /** The highest position, 0 without records: a new record goes to {@code maxSortOrder() + 1}. */
    @Query("select coalesce(max(r.sortOrder), 0) from #{#entityName} r")
    int maxSortOrder();

    /** All records in their order. */
    List<T> findAllByOrderBySortOrderAscIdAsc();
}
