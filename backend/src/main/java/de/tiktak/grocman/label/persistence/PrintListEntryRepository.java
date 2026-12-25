package de.tiktak.grocman.label.persistence;

import de.tiktak.grocman.label.domain.PrintListEntry;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Every query names the user: nobody reaches the list of someone else (W27.6). */
public interface PrintListEntryRepository extends JpaRepository<PrintListEntry, Long> {

    /** The list in the order the products were added. */
    List<PrintListEntry> findByUserIdOrderById(long userId);

    Optional<PrintListEntry> findByIdAndUserId(long id, long userId);

    /** Empties the list whatever versions its entries have by now; loaded one by one, two of them would collide. */
    @Modifying
    @Query("delete from PrintListEntry e where e.userId = :userId")
    int deleteByUserId(@Param("userId") long userId);
}
